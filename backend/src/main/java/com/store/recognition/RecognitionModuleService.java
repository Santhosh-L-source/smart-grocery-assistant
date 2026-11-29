package com.store.recognition;

import com.store.cache.CacheInvalidationService;
import com.store.dto.ProductImageResponse;
import com.store.entity.Product;
import com.store.entity.ProductImage;
import com.store.entity.User;
import com.store.exception.ResourceNotFoundException;
import com.store.recognition.dto.*;
import com.store.repository.ProductImageRepository;
import com.store.repository.ProductRepository;
import com.store.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;

@Service
public class RecognitionModuleService {

    public static final int MAX_IMAGES_PER_PRODUCT = 10;
    public static final int MAX_FRAMES_PER_MATCH = 5;
    public static final int VECTOR_DIM = 512;

    private static final Set<String> ALLOWED_VARIANTS = new HashSet<String>(
            Arrays.asList("original", "dark", "blur", "rotate", "zoom")
    );

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final VectorSearchRepository vectorSearchRepository;
    private final UserRepository userRepository;
    private final CacheInvalidationService cacheInvalidationService;

    private final double highThreshold;
    private final double lowThreshold;
    private final double ocrBoost;
    private final String configuredModel;

    public RecognitionModuleService(
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            VectorSearchRepository vectorSearchRepository,
            UserRepository userRepository,
            CacheInvalidationService cacheInvalidationService,
            @Value("${store.recognition.high:0.85}") double highThreshold,
            @Value("${store.recognition.low:0.65}") double lowThreshold,
            @Value("${store.recognition.ocr-boost:0.05}") double ocrBoost,
            @Value("${store.recognition.model:Xenova/clip-vit-base-patch32}") String configuredModel) {
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.vectorSearchRepository = vectorSearchRepository;
        this.userRepository = userRepository;
        this.cacheInvalidationService = cacheInvalidationService;
        this.highThreshold = highThreshold;
        this.lowThreshold = lowThreshold;
        this.ocrBoost = ocrBoost;
        this.configuredModel = configuredModel;
    }

    public static class ImagePayload {
        private final byte[] bytes;
        private final String contentType;
        private final String eTag;

        public ImagePayload(byte[] bytes, String contentType, String eTag) {
            this.bytes = bytes;
            this.contentType = contentType;
            this.eTag = eTag;
        }

        public byte[] getBytes() {
            return bytes;
        }

        public String getContentType() {
            return contentType;
        }

        public String getETag() {
            return eTag;
        }
    }

    private String resolveCurrentEmployeeName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()) {
            String empId = auth.getName();
            Optional<User> userOpt = userRepository.findByEmployeeId(empId);
            if (userOpt.isPresent()) {
                return userOpt.get().getName();
            }
            return empId;
        }
        return "System";
    }

    @Transactional
    public ProductImageResponse enrollMultipartImage(
            Long productId,
            MultipartFile file,
            List<VariantEmbeddingDto> embeddings,
            String model,
            boolean isPrimary) throws IOException {

        Optional<Product> optProduct = productRepository.findById(productId);
        if (!optProduct.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", productId);
        }
        Product product = optProduct.get();

        int existingCount = productImageRepository.countByProductIdAndApprovedTrue(productId);
        if (existingCount >= MAX_IMAGES_PER_PRODUCT) {
            throw new IllegalArgumentException("Maximum of " + MAX_IMAGES_PER_PRODUCT + " images allowed per product.");
        }

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Image file is required.");
        }

        byte[] imageBytes = file.getBytes();
        String contentType = ImageProcessingUtil.detectAndValidateImageContentType(imageBytes);
        byte[] thumbnailBytes = ImageProcessingUtil.generateThumbnail(imageBytes, contentType);

        String resolvedModel = validateModelName(model);
        validateEmbeddingsList(embeddings);

        if (isPrimary) {
            clearExistingPrimaryFlag(productId);
        } else if (existingCount == 0) {
            isPrimary = true;
        }

        ProductImage productImage = ProductImage.builder()
                .product(product)
                .contentType(contentType)
                .image(imageBytes)
                .thumbnail(thumbnailBytes)
                .source("ENROLLED")
                .approved(true)
                .createdBy(resolveCurrentEmployeeName())
                .isPrimary(isPrimary)
                .build();

        ProductImage savedImage = productImageRepository.saveAndFlush(productImage);

        for (VariantEmbeddingDto dto : embeddings) {
            float[] vec = toFloatArray(dto.getVector());
            vectorSearchRepository.saveEmbedding(productId, savedImage.getId(), dto.getVariant(), resolvedModel, vec);
        }

        cacheInvalidationService.evictProductAfterCommit(productId);
        cacheInvalidationService.bumpRecognitionIndexVersion();

        return toResponse(savedImage);
    }

    @Transactional(readOnly = true)
    public ImagePayload getImagePayload(Long imageId, String size) {
        Optional<ProductImage> opt = productImageRepository.findById(imageId);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("ProductImage", "id", imageId);
        }
        ProductImage img = opt.get();

        boolean wantThumb = "thumb".equalsIgnoreCase(size);
        byte[] data = wantThumb ? img.getThumbnail() : img.getImage();
        if (data == null || data.length == 0) {
            data = img.getImage();
        }
        if (data == null || data.length == 0) {
            throw new ResourceNotFoundException("ProductImageBytes", "id", imageId);
        }

        String contentType = img.getContentType() != null ? img.getContentType() : "image/jpeg";
        String eTag = ImageProcessingUtil.computeETag(imageId, wantThumb ? "thumb" : "full", data);
        return new ImagePayload(data, contentType, eTag);
    }

    @Transactional(readOnly = true)
    public ImagePayload getPrimaryImagePayload(Long productId, String size) {
        Optional<ProductImage> opt = productImageRepository
                .findFirstByProductIdAndApprovedTrueOrderByIsPrimaryDescCreatedAtAsc(productId);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("PrimaryImage", "productId", productId);
        }
        return getImagePayload(opt.get().getId(), size);
    }

    @Transactional
    public void deleteProductImage(Long productId, Long imageId) {
        Optional<ProductImage> opt = productImageRepository.findById(imageId);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("ProductImage", "id", imageId);
        }
        ProductImage img = opt.get();
        if (img.getProduct() == null || !img.getProduct().getId().equals(productId)) {
            throw new ResourceNotFoundException("ProductImage", "id", imageId);
        }

        boolean wasPrimary = img.isPrimary();
        vectorSearchRepository.deleteByImageId(imageId);
        productImageRepository.delete(img);

        if (wasPrimary) {
            Optional<ProductImage> nextOpt = productImageRepository
                    .findFirstByProductIdAndApprovedTrueOrderByIsPrimaryDescCreatedAtAsc(productId);
            if (nextOpt.isPresent()) {
                ProductImage next = nextOpt.get();
                next.setPrimary(true);
                productImageRepository.save(next);
            }
        }

        cacheInvalidationService.evictProductAfterCommit(productId);
        cacheInvalidationService.bumpRecognitionIndexVersion();
    }

    @Transactional(readOnly = true)
    public List<ProductImageResponse> getApprovedProductImages(Long productId) {
        List<ProductImage> list = productImageRepository
                .findByProductIdAndApprovedTrueOrderByIsPrimaryDescCreatedAtAsc(productId);
        List<ProductImageResponse> result = new ArrayList<ProductImageResponse>();
        for (ProductImage pi : list) {
            result.add(toResponse(pi));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public RecognitionMatchResponse matchFrames(RecognitionMatchRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Recognition request body is required.");
        }
        String resolvedModel = validateModelName(request.getModel());

        List<List<Float>> frames = request.getFrames();
        if (frames == null || frames.isEmpty()) {
            throw new IllegalArgumentException("At least 1 frame vector is required.");
        }
        if (frames.size() > MAX_FRAMES_PER_MATCH) {
            throw new IllegalArgumentException("Maximum " + MAX_FRAMES_PER_MATCH + " frames allowed per match request.");
        }

        List<float[]> frameVectors = new ArrayList<float[]>();
        for (List<Float> f : frames) {
            frameVectors.add(toFloatArray(f));
        }

        // For each frame: find top 5 nearest approved embeddings, keep best score per product for that frame
        Map<Long, List<Double>> productFrameScores = new HashMap<Long, List<Double>>();

        for (float[] vec : frameVectors) {
            // Fetch top 15 nearest approved embeddings so multiple variants of one product do not crowd out other candidate products
            List<VectorSearchRepository.EmbeddingMatchRow> nearest =
                    vectorSearchRepository.findTopMatchesForFrame(vec, resolvedModel, 15);

            Map<Long, Double> frameBestByProduct = new HashMap<Long, Double>();
            for (VectorSearchRepository.EmbeddingMatchRow row : nearest) {
                Double prev = frameBestByProduct.get(row.getProductId());
                if (prev == null || row.getSimilarity() > prev) {
                    frameBestByProduct.put(row.getProductId(), row.getSimilarity());
                }
                if (frameBestByProduct.size() >= 5 && !frameBestByProduct.containsKey(row.getProductId())) {
                    continue;
                }
            }

            for (Map.Entry<Long, Double> entry : frameBestByProduct.entrySet()) {
                List<Double> scores = productFrameScores.get(entry.getKey());
                if (scores == null) {
                    scores = new ArrayList<Double>();
                    productFrameScores.put(entry.getKey(), scores);
                }
                scores.add(entry.getValue());
            }
        }

        if (productFrameScores.isEmpty()) {
            return RecognitionMatchResponse.builder()
                    .tier("NONE")
                    .matches(new ArrayList<RecognitionMatchProductDto>())
                    .model(resolvedModel)
                    .message("Not sure - retake or search by name.")
                    .build();
        }

        // Average best similarity across submitted frames & fetch authoritative product rows from PostgreSQL
        String ocrNormalized = request.getOcrText() != null ? request.getOcrText().toLowerCase().trim() : "";
        int totalFrames = frameVectors.size();

        // Batch-fetch all candidate products and their primary images to avoid N+1 queries
        Set<Long> candidateProductIds = productFrameScores.keySet();
        List<Product> allProducts = productRepository.findAllById(candidateProductIds);
        Map<Long, Product> productMap = new HashMap<Long, Product>();
        for (Product p : allProducts) {
            if (p.isActive()) {
                productMap.put(p.getId(), p);
            }
        }

        // Batch-fetch primary images for all candidate products
        Map<Long, Long> primaryImageIds = new HashMap<Long, Long>();
        for (Long pid : candidateProductIds) {
            if (productMap.containsKey(pid)) {
                Optional<ProductImage> primaryOpt = productImageRepository
                        .findFirstByProductIdAndApprovedTrueOrderByIsPrimaryDescCreatedAtAsc(pid);
                if (primaryOpt.isPresent()) {
                    primaryImageIds.put(pid, primaryOpt.get().getId());
                }
            }
        }

        // Phase 1: Compute raw visual scores for all candidates
        List<RecognitionMatchProductDto> candidates = new ArrayList<RecognitionMatchProductDto>();
        Map<Long, Double> rawVisualScores = new HashMap<Long, Double>();
        for (Map.Entry<Long, List<Double>> entry : productFrameScores.entrySet()) {
            Long productId = entry.getKey();
            Product product = productMap.get(productId);
            if (product == null) {
                continue;
            }

            double sum = 0.0;
            for (Double s : entry.getValue()) {
                sum += s;
            }
            double avgScore = sum / totalFrames;
            rawVisualScores.put(productId, avgScore);

            candidates.add(RecognitionMatchProductDto.builder()
                    .id(product.getId())
                    .name(product.getName())
                    .nameTa(product.getNameTa())
                    .brand(product.getBrand())
                    .price(product.getSellingPrice())
                    .stock(product.getStockQuantity())
                    .unit(product.getUnit())
                    .primaryImageId(primaryImageIds.get(productId))
                    .imageUrl(product.getImageUrl())
                    .score(avgScore)
                    .build());
        }

        // Phase 2: Detect variant conflict — same brand, close visual scores, different prices
        boolean variantConflict = false;
        if (candidates.size() >= 2) {
            candidates.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));
            RecognitionMatchProductDto first = candidates.get(0);
            for (int i = 1; i < Math.min(5, candidates.size()); i++) {
                RecognitionMatchProductDto other = candidates.get(i);
                double scoreDiff = first.getScore() - other.getScore();
                boolean sameBrand = first.getBrand() != null && other.getBrand() != null
                        && first.getBrand().equalsIgnoreCase(other.getBrand());
                boolean differentPrice = first.getPrice() != null && other.getPrice() != null
                        && first.getPrice().compareTo(other.getPrice()) != 0;
                if (first.getScore() >= lowThreshold && scoreDiff < 0.05 && sameBrand && differentPrice) {
                    variantConflict = true;
                    break;
                }
            }
        }

        // Phase 3: Apply OCR boosts — stronger when variant conflict is detected
        double priceBoost = variantConflict ? 0.15 : 0.03;
        if (!ocrNormalized.isEmpty()) {
            for (RecognitionMatchProductDto cand : candidates) {
                Product product = productMap.get(cand.getId());
                if (product == null) continue;
                double boostedScore = cand.getScore();

                boolean nameMatch = product.getName() != null
                        && ocrNormalized.contains(product.getName().toLowerCase().trim());
                boolean brandMatch = product.getBrand() != null && !product.getBrand().trim().isEmpty()
                        && ocrNormalized.contains(product.getBrand().toLowerCase().trim());
                if (nameMatch || brandMatch) {
                    boostedScore = Math.min(1.0, boostedScore + ocrBoost);
                }

                // Price-token matching with configurable boost strength
                if (product.getSellingPrice() != null) {
                    String priceInt = String.valueOf(product.getSellingPrice().intValue());
                    // Match ₹5, Rs.5, Rs 5, MRP 5, /5, and standalone 5
                    if (ocrNormalized.matches(".*(?:₹|rs\\.?\\s*|mrp\\s*|/\\s*)" + priceInt + "(?:\\b|\\.00|/|\\s).*")
                            || ocrNormalized.matches(".*\\b" + priceInt + "(?:\\.00)?\\b.*")) {
                        boostedScore = Math.min(1.0, boostedScore + priceBoost);
                    }
                    // Penalize candidates whose price does NOT appear in OCR during variant conflict
                    if (variantConflict
                            && !ocrNormalized.contains(priceInt)
                            && !ocrNormalized.contains("₹" + priceInt)) {
                        boostedScore = Math.max(0.0, boostedScore - 0.08);
                    }
                }

                cand.setScore(boostedScore);
            }
        }

        // Re-sort after OCR boosts
        candidates.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));

        List<RecognitionMatchProductDto> top3 = new ArrayList<RecognitionMatchProductDto>();
        for (int i = 0; i < Math.min(3, candidates.size()); i++) {
            top3.add(candidates.get(i));
        }

        if (top3.isEmpty()) {
            return RecognitionMatchResponse.builder()
                    .tier("NONE")
                    .matches(top3)
                    .model(resolvedModel)
                    .message("Not sure - retake or search by name.")
                    .variantConflict(false)
                    .build();
        }

        double bestScore = top3.get(0).getScore();
        String tier;
        String message;

        // Force MEDIUM tier when variant conflict detected — always show picker
        if (variantConflict) {
            tier = "MEDIUM";
            message = "Similar products detected — please confirm the correct variant (check price on pack).";
        } else if (bestScore >= highThreshold) {
            tier = "HIGH";
            message = "High confidence match found.";
        } else if (bestScore >= lowThreshold) {
            tier = "MEDIUM";
            message = "Moderate confidence. Please select the correct product.";
        } else {
            tier = "NONE";
            message = "Not sure - retake or search by name.";
        }

        return RecognitionMatchResponse.builder()
                .tier(tier)
                .matches(top3)
                .model(resolvedModel)
                .message(message)
                .variantConflict(variantConflict)
                .build();
    }

    @Transactional
    public ProductImageResponse submitCorrection(CorrectionRequest request) {
        if (request == null || request.getProductId() == null) {
            throw new IllegalArgumentException("productId is required.");
        }
        Optional<Product> productOpt = productRepository.findByIdAndActiveTrue(request.getProductId());
        if (!productOpt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", request.getProductId());
        }
        Product product = productOpt.get();

        if (request.getImage() == null || request.getImage().trim().isEmpty()) {
            throw new IllegalArgumentException("Correction image is required.");
        }

        byte[] imageBytes = decodeBase64Image(request.getImage());
        String contentType = ImageProcessingUtil.detectAndValidateImageContentType(imageBytes);
        byte[] thumbnailBytes = ImageProcessingUtil.generateThumbnail(imageBytes, contentType);

        String resolvedModel = validateModelName(request.getModel());
        validateEmbeddingsList(request.getEmbeddings());

        ProductImage correctionImage = ProductImage.builder()
                .product(product)
                .contentType(contentType)
                .image(imageBytes)
                .thumbnail(thumbnailBytes)
                .source("CORRECTION")
                .approved(false)
                .createdBy(resolveCurrentEmployeeName())
                .isPrimary(false)
                .build();

        ProductImage saved = productImageRepository.saveAndFlush(correctionImage);

        for (VariantEmbeddingDto dto : request.getEmbeddings()) {
            float[] vec = toFloatArray(dto.getVector());
            vectorSearchRepository.saveEmbedding(
                    product.getId(), saved.getId(), dto.getVariant(), resolvedModel, vec);
        }

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<PendingCorrectionResponse> getPendingCorrections() {
        List<ProductImage> pending = productImageRepository.findPendingBySourceWithProduct("CORRECTION");
        List<PendingCorrectionResponse> result = new ArrayList<PendingCorrectionResponse>();
        for (ProductImage pi : pending) {
            result.add(PendingCorrectionResponse.builder()
                    .imageId(pi.getId())
                    .productId(pi.getProduct() != null ? pi.getProduct().getId() : null)
                    .productName(pi.getProduct() != null ? pi.getProduct().getName() : "Unknown")
                    .contentType(pi.getContentType())
                    .submittedBy(pi.getCreatedBy())
                    .createdAt(pi.getCreatedAt())
                    .build());
        }
        return result;
    }

    @Transactional
    public ProductImageResponse approveCorrection(Long imageId) {
        Optional<ProductImage> opt = productImageRepository.findById(imageId);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("ProductImage", "id", imageId);
        }
        ProductImage img = opt.get();
        img.setApproved(true);
        ProductImage saved = productImageRepository.saveAndFlush(img);

        if (saved.getProduct() != null) {
            cacheInvalidationService.evictProductAfterCommit(saved.getProduct().getId());
        }
        cacheInvalidationService.bumpRecognitionIndexVersion();
        return toResponse(saved);
    }

    @Transactional
    public void rejectCorrection(Long imageId) {
        Optional<ProductImage> opt = productImageRepository.findById(imageId);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("ProductImage", "id", imageId);
        }
        ProductImage img = opt.get();
        vectorSearchRepository.deleteByImageId(imageId);
        productImageRepository.delete(img);
        cacheInvalidationService.bumpRecognitionIndexVersion();
    }

    @Transactional(readOnly = true)
    public CalibrationReportResponse runCalibration() {
        List<VectorSearchRepository.CalibrationEmbeddingRow> all =
                vectorSearchRepository.findAllApprovedEmbeddings(configuredModel);

        Map<Long, List<VectorSearchRepository.CalibrationEmbeddingRow>> byProduct =
                new HashMap<Long, List<VectorSearchRepository.CalibrationEmbeddingRow>>();
        for (VectorSearchRepository.CalibrationEmbeddingRow row : all) {
            List<VectorSearchRepository.CalibrationEmbeddingRow> list = byProduct.get(row.getProductId());
            if (list == null) {
                list = new ArrayList<VectorSearchRepository.CalibrationEmbeddingRow>();
                byProduct.put(row.getProductId(), list);
            }
            list.add(row);
        }

        double totalSameSim = 0.0;
        int sameCount = 0;
        double totalDiffSim = 0.0;
        int diffCount = 0;
        int correctTop1 = 0;
        int evaluatedQueries = 0;

        List<CalibrationReportResponse.CalibrationProductResult> productResults =
                new ArrayList<CalibrationReportResponse.CalibrationProductResult>();

        for (Map.Entry<Long, List<VectorSearchRepository.CalibrationEmbeddingRow>> entry : byProduct.entrySet()) {
            Long productId = entry.getKey();
            List<VectorSearchRepository.CalibrationEmbeddingRow> prodEmbeddings = entry.getValue();
            Optional<Product> prodOpt = productRepository.findByIdAndActiveTrue(productId);
            String productName = prodOpt.isPresent() ? prodOpt.get().getName() : "Product #" + productId;
            int approvedImages = productImageRepository.countByProductIdAndApprovedTrue(productId);

            double intraSum = 0.0;
            int intraCount = 0;
            double maxInter = 0.0;

            for (VectorSearchRepository.CalibrationEmbeddingRow queryRow : prodEmbeddings) {
                double bestScore = -1.0;
                Long bestProductId = null;

                for (VectorSearchRepository.CalibrationEmbeddingRow targetRow : all) {
                    if (queryRow.getImageId().equals(targetRow.getImageId())) {
                        continue; // Hold out all embeddings belonging to the held-out image
                    }
                    double sim = VectorSearchRepository.cosineSimilarity(queryRow.getVector(), targetRow.getVector());
                    if (sim > bestScore) {
                        bestScore = sim;
                        bestProductId = targetRow.getProductId();
                    }
                    if (targetRow.getProductId().equals(productId)) {
                        intraSum += sim;
                        intraCount++;
                        totalSameSim += sim;
                        sameCount++;
                    } else {
                        if (sim > maxInter) {
                            maxInter = sim;
                        }
                        totalDiffSim += sim;
                        diffCount++;
                    }
                }

                if (bestProductId != null) {
                    evaluatedQueries++;
                    if (bestProductId.equals(productId)) {
                        correctTop1++;
                    }
                }
            }

            productResults.add(CalibrationReportResponse.CalibrationProductResult.builder()
                    .productId(productId)
                    .productName(productName)
                    .approvedImageCount(approvedImages)
                    .embeddingCount(prodEmbeddings.size())
                    .avgIntraProductScore(intraCount > 0 ? intraSum / intraCount : 0.0)
                    .maxInterProductScore(maxInter)
                    .readyForScanning(approvedImages >= 3)
                    .build());
        }

        double avgSame = sameCount > 0 ? totalSameSim / sameCount : 0.85;
        double avgDiff = diffCount > 0 ? totalDiffSim / diffCount : 0.45;
        double accuracy = evaluatedQueries > 0 ? (double) correctTop1 / evaluatedQueries : 0.0;
        double recLow = Math.max(0.50, Math.min(0.80, (avgSame + avgDiff) / 2.0));
        double recHigh = Math.max(recLow + 0.10, Math.min(0.95, avgSame - 0.05));

        return CalibrationReportResponse.builder()
                .totalProductsEvaluated(productResults.size())
                .totalEmbeddingsEvaluated(all.size())
                .averageSameProductSimilarity(avgSame)
                .averageDifferentProductSimilarity(avgDiff)
                .top1Accuracy(accuracy)
                .recommendedHighThreshold(recHigh)
                .recommendedLowThreshold(recLow)
                .note("Calibrate with your own products.")
                .products(productResults)
                .build();
    }

    private void clearExistingPrimaryFlag(Long productId) {
        List<ProductImage> existing = productImageRepository.findByProductId(productId);
        for (ProductImage pi : existing) {
            if (pi.isPrimary()) {
                pi.setPrimary(false);
                productImageRepository.save(pi);
            }
        }
    }

    private String validateModelName(String model) {
        if (model == null || model.trim().isEmpty()) {
            throw new IllegalArgumentException("Model name is required and must be " + configuredModel);
        }
        String trimmed = model.trim();
        if (!configuredModel.equals(trimmed)) {
            throw new IllegalArgumentException(
                    "Model mismatch: expected '" + configuredModel + "', got '" + trimmed + "'.");
        }
        return trimmed;
    }

    private void validateEmbeddingsList(List<VariantEmbeddingDto> embeddings) {
        if (embeddings == null || embeddings.isEmpty()) {
            throw new IllegalArgumentException("At least one variant embedding is required.");
        }
        for (VariantEmbeddingDto dto : embeddings) {
            if (dto.getVariant() == null || !ALLOWED_VARIANTS.contains(dto.getVariant())) {
                throw new IllegalArgumentException(
                        "Invalid variant '" + dto.getVariant() + "'. Allowed: original, dark, blur, rotate, zoom.");
            }
            toFloatArray(dto.getVector());
        }
    }

    private float[] toFloatArray(List<Float> vector) {
        if (vector == null || vector.size() != VECTOR_DIM) {
            int actual = vector == null ? 0 : vector.size();
            throw new IllegalArgumentException(
                    "Invalid vector length: expected " + VECTOR_DIM + " floats, got " + actual + ".");
        }
        float[] result = new float[VECTOR_DIM];
        for (int i = 0; i < VECTOR_DIM; i++) {
            Float v = vector.get(i);
            if (v == null || Float.isNaN(v) || Float.isInfinite(v)) {
                throw new IllegalArgumentException("Vector contains invalid float value at index " + i);
            }
            result[i] = v;
        }
        return result;
    }

    private byte[] decodeBase64Image(String raw) {
        String data = raw.trim();
        if (data.startsWith("data:")) {
            int comma = data.indexOf(",");
            if (comma != -1) {
                data = data.substring(comma + 1);
            }
        }
        try {
            return Base64.getDecoder().decode(data);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid base64 image encoding.");
        }
    }

    private ProductImageResponse toResponse(ProductImage image) {
        return ProductImageResponse.builder()
                .id(image.getId())
                .productId(image.getProduct() != null ? image.getProduct().getId() : null)
                .imagePath(image.getImagePath())
                .contentType(image.getContentType())
                .source(image.getSource())
                .approved(image.isApproved())
                .isPrimary(image.isPrimary())
                .createdBy(image.getCreatedBy())
                .createdAt(image.getCreatedAt())
                .build();
    }
}
