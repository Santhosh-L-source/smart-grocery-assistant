package com.store.service;

import com.store.dto.ImageRecognitionRequest;
import com.store.dto.ImageRecognitionResponse;
import com.store.dto.ProductImageResponse;
import com.store.dto.ProductMatchDto;
import com.store.entity.Product;
import com.store.entity.ProductImage;
import com.store.exception.ResourceNotFoundException;
import com.store.recognition.ImageProcessingUtil;
import com.store.repository.ProductImageRepository;
import com.store.repository.ProductRepository;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class ProductRecognitionService {

    private static final Logger log = LoggerFactory.getLogger(ProductRecognitionService.class);

    private static final double HIGH_CONFIDENCE_THRESHOLD = 0.70;
    private static final double MEDIUM_CONFIDENCE_THRESHOLD = 0.45;

    public static class CachedReferenceImage {
        private final Long productId;
        private final String name;
        private final java.math.BigDecimal sellingPrice;
        private final java.math.BigDecimal stockQuantity;
        private final com.store.enums.Unit unit;
        private final String imageUrl;
        private final float[] embedding;

        public CachedReferenceImage(Long productId, String name, java.math.BigDecimal sellingPrice,
                java.math.BigDecimal stockQuantity, com.store.enums.Unit unit, String imageUrl, float[] embedding) {
            this.productId = productId;
            this.name = name;
            this.sellingPrice = sellingPrice;
            this.stockQuantity = stockQuantity;
            this.unit = unit;
            this.imageUrl = imageUrl;
            this.embedding = embedding;
        }

        public Long getProductId() {
            return productId;
        }

        public String getName() {
            return name;
        }

        public java.math.BigDecimal getSellingPrice() {
            return sellingPrice;
        }

        public java.math.BigDecimal getStockQuantity() {
            return stockQuantity;
        }

        public com.store.enums.Unit getUnit() {
            return unit;
        }

        public String getImageUrl() {
            return imageUrl;
        }

        public float[] getEmbedding() {
            return embedding;
        }
    }

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final FileStorageService fileStorageService;
    private final ImageEmbeddingService imageEmbeddingService;

    private final AtomicReference<List<CachedReferenceImage>> cachedReferenceImages =
            new AtomicReference<>(Collections.emptyList());

    private final ScheduledExecutorService initExecutor =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "recognition-init");
                t.setDaemon(true);
                return t;
            });

    public ProductRecognitionService(ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            FileStorageService fileStorageService,
            ImageEmbeddingService imageEmbeddingService) {
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.fileStorageService = fileStorageService;
        this.imageEmbeddingService = imageEmbeddingService;
    }

    @PostConstruct
    public void initReindex() {
        initExecutor.schedule(() -> {
            try {
                reindexAllProductImages();
                refreshCache();
            } catch (Exception e) {
                log.warn("Auto-reindex deferred: {}", e.getMessage());
            }
        }, 2, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void shutdown() {
        initExecutor.shutdownNow();
    }

    public synchronized void refreshCache() {
        try {
            List<ProductImage> dbImages = productImageRepository.findAllActiveProductImages();
            List<CachedReferenceImage> fresh = new ArrayList<>();
            for (ProductImage pi : dbImages) {
                Product p = pi.getProduct();
                if (p != null && p.isActive()) {
                    float[] emb = imageEmbeddingService.deserializeEmbedding(pi.getEmbedding());
                    fresh.add(new CachedReferenceImage(
                            p.getId(),
                            p.getName(),
                            p.getSellingPrice(),
                            p.getStockQuantity(),
                            p.getUnit(),
                            p.getImageUrl(),
                            emb));
                }
            }
            cachedReferenceImages.set(Collections.unmodifiableList(fresh));
            log.info("Refreshed in-memory recognition cache: {} products loaded for instantaneous matching",
                    fresh.size());
        } catch (Exception e) {
            log.warn("Error refreshing recognition cache: {}", e.getMessage());
        }
    }

    @Transactional
    public int reindexAllProductImages() {
        List<ProductImage> allImages = productImageRepository.findAll();
        int count = 0;

        for (ProductImage pi : allImages) {
            try {
                byte[] bytes = null;
                String path = pi.getImagePath();
                if (path != null && !path.trim().isEmpty()) {
                    try {
                        bytes = fileStorageService.loadBytes(path);
                    } catch (Exception fileEx) {
                        log.debug("File missing for image ID {}, trying BYTEA fallback", pi.getId());
                    }
                }
                if ((bytes == null || bytes.length == 0) && pi.getImage() != null && pi.getImage().length > 0) {
                    bytes = pi.getImage();
                }
                if (bytes != null && bytes.length > 0) {
                    float[] embedding = imageEmbeddingService.generateEmbedding(bytes);
                    pi.setEmbedding(imageEmbeddingService.serializeEmbedding(embedding));
                    productImageRepository.save(pi);
                    count++;
                }
            } catch (Exception e) {
                log.warn("Failed re-indexing image ID {}: {}", pi.getId(), e.getMessage());
            }
        }
        refreshCache();
        log.info("Successfully re-indexed {} product images with enhanced computer vision embeddings", count);
        return count;
    }

    @Transactional
    public ProductImageResponse addReferenceImage(Long productId, String base64Data, boolean isPrimary)
            throws IOException {
        Optional<Product> optProduct = productRepository.findById(productId);
        if (!optProduct.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", productId);
        }
        Product product = optProduct.get();

        String storedPath = fileStorageService.storeBase64Image(base64Data);
        byte[] imageBytes = fileStorageService.loadBytes(storedPath);
        float[] embedding = imageEmbeddingService.generateEmbedding(imageBytes);
        String serializedEmbedding = imageEmbeddingService.serializeEmbedding(embedding);

        String contentType = ImageProcessingUtil.detectAndValidateImageContentType(imageBytes);
        byte[] thumbnailBytes = null;
        try {
            thumbnailBytes = ImageProcessingUtil.generateThumbnail(imageBytes, contentType);
        } catch (Exception e) {
            log.warn("Thumbnail generation failed for product {}: {}", productId, e.getMessage());
        }

        if (isPrimary) {
            List<ProductImage> existing = productImageRepository.findByProductId(productId);

            for (ProductImage pi : existing) {
                if (pi.isPrimary()) {
                    pi.setPrimary(false);
                    productImageRepository.save(pi);
                }
            }
            product.setImageUrl(storedPath);
            productRepository.save(product);
        } else if (product.getImageUrl() == null || product.getImageUrl().trim().isEmpty()) {
            isPrimary = true;
            product.setImageUrl(storedPath);
            productRepository.save(product);
        }

        ProductImage productImage = ProductImage.builder()
                .product(product)
                .imagePath(storedPath)
                .embedding(serializedEmbedding)
                .contentType(contentType)
                .image(imageBytes)
                .thumbnail(thumbnailBytes)
                .source("ENROLLED")
                .approved(true)
                .isPrimary(isPrimary)
                .build();

        ProductImage saved = productImageRepository.save(productImage);
        refreshCache();
        log.info("Saved reference image for product {} (ID: {}) with 512-dim embedding", product.getName(),
                product.getId());

        return toImageResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<ProductImageResponse> getProductImages(Long productId) {
        List<ProductImage> list = productImageRepository.findByProductId(productId);
        List<ProductImageResponse> responses = new ArrayList<>();
        for (ProductImage pi : list) {
            responses.add(toImageResponse(pi));
        }
        return responses;
    }

    public ImageRecognitionResponse recognizeProduct(ImageRecognitionRequest request) {
        if (request == null || request.getImageBase64() == null || request.getImageBase64().trim().isEmpty()) {
            return ImageRecognitionResponse.builder()
                    .matchFound(false)
                    .confidenceLevel("LOW")
                    .message("No image provided. Please capture a product photo.")
                    .build();
        }

        String base64 = request.getImageBase64().trim();
        if (base64.startsWith("data:")) {
            int comma = base64.indexOf(",");
            if (comma != -1) {
                base64 = base64.substring(comma + 1);
            }
        }

        byte[] capturedBytes;
        try {
            capturedBytes = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            return ImageRecognitionResponse.builder()
                    .matchFound(false)
                    .confidenceLevel("LOW")
                    .message("Invalid image data.")
                    .build();
        }

        float[] capturedEmbedding = imageEmbeddingService.generateEmbedding(capturedBytes);

        List<CachedReferenceImage> snapshot = cachedReferenceImages.get();
        if (snapshot.isEmpty()) {
            refreshCache();
            snapshot = cachedReferenceImages.get();
        }

        if (snapshot.isEmpty()) {
            return ImageRecognitionResponse.builder()
                    .matchFound(false)
                    .confidenceLevel("LOW")
                    .message("No reference product images registered in catalog. Ask Admin to register product images.")
                    .build();
        }

        Map<Long, Double> productBestScores = new HashMap<>();
        Map<Long, CachedReferenceImage> productMeta = new HashMap<>();

        for (CachedReferenceImage ref : snapshot) {
            double similarity = imageEmbeddingService.calculateCosineSimilarity(capturedEmbedding, ref.getEmbedding());
            Long pId = ref.getProductId();
            productMeta.put(pId, ref);

            Double currentBest = productBestScores.get(pId);
            if (currentBest == null || similarity > currentBest) {
                productBestScores.put(pId, similarity);
            }
        }

        // Batch-fetch live product data to avoid N+1 queries
        Set<Long> productIds = productBestScores.keySet();
        List<Product> liveProducts = productRepository.findAllById(productIds);
        Map<Long, Product> liveProductMap = new HashMap<>();
        for (Product p : liveProducts) {
            if (p.isActive()) {
                liveProductMap.put(p.getId(), p);
            }
        }

        List<ProductMatchDto> rankedMatches = new ArrayList<>();
        for (Map.Entry<Long, Double> entry : productBestScores.entrySet()) {
            Long pId = entry.getKey();
            double score = entry.getValue();
            CachedReferenceImage meta = productMeta.get(pId);

            Product liveProduct = liveProductMap.get(pId);
            java.math.BigDecimal livePrice = liveProduct != null ? liveProduct.getSellingPrice() : meta.getSellingPrice();
            java.math.BigDecimal liveStock = liveProduct != null ? liveProduct.getStockQuantity() : meta.getStockQuantity();
            com.store.enums.Unit liveUnit = liveProduct != null ? liveProduct.getUnit() : meta.getUnit();
            String liveName = liveProduct != null ? liveProduct.getName() : meta.getName();

            rankedMatches.add(ProductMatchDto.builder()
                    .productId(meta.getProductId())
                    .name(liveName)
                    .sellingPrice(livePrice)
                    .stockQuantity(liveStock)
                    .unit(liveUnit)
                    .imageUrl(meta.getImageUrl())
                    .similarityScore(score)
                    .confidencePercentage((int) Math.round(score * 100))
                    .build());
        }

        rankedMatches.sort((a, b) -> Double.compare(b.getSimilarityScore(), a.getSimilarityScore()));

        if (rankedMatches.isEmpty()) {
            return ImageRecognitionResponse.builder()
                    .matchFound(false)
                    .confidenceLevel("LOW")
                    .message("No product matches found.")
                    .build();
        }

        ProductMatchDto best = rankedMatches.get(0);
        double topScore = best.getSimilarityScore();

        if (topScore >= HIGH_CONFIDENCE_THRESHOLD) {
            List<ProductMatchDto> topList = new ArrayList<>();
            topList.add(best);
            return ImageRecognitionResponse.builder()
                    .matchFound(true)
                    .confidenceLevel("HIGH")
                    .bestMatch(best)
                    .topMatches(topList)
                    .message("Product identified (" + best.getConfidencePercentage() + "% match).")
                    .build();
        } else if (topScore >= MEDIUM_CONFIDENCE_THRESHOLD) {
            List<ProductMatchDto> topThree = new ArrayList<>();
            for (int i = 0; i < Math.min(3, rankedMatches.size()); i++) {
                topThree.add(rankedMatches.get(i));
            }
            return ImageRecognitionResponse.builder()
                    .matchFound(true)
                    .confidenceLevel("MEDIUM")
                    .bestMatch(best)
                    .topMatches(topThree)
                    .message("Moderate confidence (" + best.getConfidencePercentage() + "%). Please confirm below.")
                    .build();
        } else {
            List<ProductMatchDto> suggestions = new ArrayList<>();
            for (int i = 0; i < Math.min(3, rankedMatches.size()); i++) {
                suggestions.add(rankedMatches.get(i));
            }
            return ImageRecognitionResponse.builder()
                    .matchFound(false)
                    .confidenceLevel("LOW")
                    .bestMatch(best)
                    .topMatches(suggestions)
                    .message("Low visual confidence (" + best.getConfidencePercentage()
                            + "%). Check suggestions below or search manually.")
                    .build();
        }
    }

    private ProductImageResponse toImageResponse(ProductImage image) {
        return ProductImageResponse.builder()
                .id(image.getId())
                .productId(image.getProduct() != null ? image.getProduct().getId() : null)
                .imagePath(image.getImagePath())
                .isPrimary(image.isPrimary())
                .createdAt(image.getCreatedAt())
                .build();
    }
}
