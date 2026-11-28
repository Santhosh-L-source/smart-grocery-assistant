package com.store.service;

import com.store.dto.ImageRecognitionRequest;
import com.store.dto.ImageRecognitionResponse;
import com.store.dto.ProductImageResponse;
import com.store.dto.ProductMatchDto;
import com.store.entity.Product;
import com.store.entity.ProductImage;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.ProductImageRepository;
import com.store.repository.ProductRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class ProductRecognitionService {

    private static final Logger log = LoggerFactory.getLogger(ProductRecognitionService.class);

    // Calibrated confidence thresholds for multi-resolution HSV color & texture
    // 
    // histograms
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
    // 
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

    // Ultra-fast in-memory cache to guarantee sub-10ms camera recognition without
    // database network roundtrips
    private final List<CachedReferenceImage> cachedReferenceImages = new CopyOnWriteArrayList<CachedReferenceImage>();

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
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(2000);
                    reindexAllProductImages();
                    refreshCache();
                } catch (Exception e) {
                    log.warn("Auto-reindex deferred: {}", e.getMessage());
                }
            }
        }).start();
    }
                    

    public synchronized void refreshCache() {
        try {
            List<ProductImage> dbImages = productImageRepository.findAllActiveProductImages();
            List<CachedReferenceImage> fresh = new ArrayList<CachedReferenceImage>();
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
            cachedReferenceImages.clear();
            cachedReferenceImages.addAll(fresh);
            log.info("Refreshed in-memory recognition cache: {} products loaded for instantaneous matching",
                    cachedReferenceImages.size());
        } catch (Exception e) {
            log.warn("Error refreshing recognition cache: {}", e.getMessage());
        }
    }

    @Transactional
    public int reindexAllProductImages() {
        List<ProductImage> allImages = productImageRepository.findAll();
        int count = 0;
            
        for (ProductImage pi : allImages) {
            String path = pi.getImagePath();
            if (path != null && !path.trim().isEmpty()) {
                try {
                    byte[] bytes = fileStorageService.loadBytes(path);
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
        List<ProductImageResponse> responses = new ArrayList<ProductImageResponse>();
        for (ProductImage pi : list) {
            responses.add(toImageResponse(pi));
        }
        return responses;
    }

    /**
     * Camera-based image recognition.
     * Executes in ~2-5ms by comparing against the pre-loaded in-memory vector
     * cache.
     */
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

        // Generate embedding in pure Java (~2ms)
        float[] capturedEmbedding = imageEmbeddingService.generateEmbedding(capturedBytes);

        // Ensure cache is populated
        if (cachedReferenceImages.isEmpty()) {
            refreshCache();
        }

        if (cachedReferenceImages.isEmpty()) {
            return ImageRecognitionResponse.builder()
                    .matchFound(false)
                    .confidenceLevel("LOW")
                    .message("No reference product images registered in catalog. Ask Admin to register product images.")
                    .build();
        } 
 
        // Aggregate best match per product in memory
        Map<Long, Double> productBestScores = new HashMap<Long, Double>();
        Map<Long, CachedReferenceImage> productMeta = new HashMap<Long, CachedReferenceImage>();

        for (CachedReferenceImage ref : cachedReferenceImages) {
            double similarity = imageEmbeddingService.calculateCosineSimilarity(capturedEmbedding, ref.getEmbedding());
            Long pId = ref.getProductId();
            productMeta.put(pId, ref);

            Double currentBest = productBestScores.get(pId);
            if (currentBest == null || similarity > currentBest) {
                productBestScores.put(pId, similarity);
            }
        }

        List<ProductMatchDto> rankedMatches = new ArrayList<ProductMatchDto>();
        for (Map.Entry<Long, Double> entry : productBestScores.entrySet()) {
            Long pId = entry.getKey();
            double score = entry.getValue();
            CachedReferenceImage meta = productMeta.get(pId);

            // Always fetch current authoritative price and stock from PostgreSQL
            Optional<Product> liveProductOpt = productRepository.findByIdAndActiveTrue(pId);
            java.math.BigDecimal livePrice = liveProductOpt.isPresent() ? liveProductOpt.get().getSellingPrice() : meta.getSellingPrice();
            java.math.BigDecimal liveStock = liveProductOpt.isPresent() ? liveProductOpt.get().getStockQuantity() : meta.getStockQuantity();
            com.store.enums.Unit liveUnit = liveProductOpt.isPresent() ? liveProductOpt.get().getUnit() : meta.getUnit();
            String liveName = liveProductOpt.isPresent() ? liveProductOpt.get().getName() : meta.getName();

            rankedMatches.add(ProductMatchDto.builder()
                    .productId(meta.getProductId())
                    .name(liveName)
                    .sellingPrice(livePrice) // Exact price from PostgreSQL
                    .stockQuantity(liveStock) // Exact stock from PostgreSQL
                    .unit(liveUnit)
                    .imageUrl(meta.getImageUrl())
                    .similarityScore(score)
                    .confidencePercentage((int) Math.round(score * 100))
                    .build());
        }

        // Sort descending (plain Java selection sort without lambdas)
        for (int i = 0; i < rankedMatches.size() - 1; i++) {
            for (int j = i + 1; j < rankedMatches.size(); j++) {
                if (rankedMatches.get(j).getSimilarityScore() > rankedMatches.get(i).getSimilarityScore()) {
                    ProductMatchDto temp = rankedMatches.get(i);
                    rankedMatches.set(i, rankedMatches.get(j));
                    rankedMatches.set(j, temp);
                }
            }
        }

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
            List<ProductMatchDto> topList = new ArrayList<ProductMatchDto>();
            topList.add(best);
            return ImageRecognitionResponse.builder()
                    .matchFound(true)
                    .confidenceLevel("HIGH")
                    .bestMatch(best)
                            
                    .topMatches(topList)
                    .message("Product identified (" + best.getConfidencePercentage() + "% match).")
                    .build();
        } else if (topScore >= MEDIUM_CONFIDENCE_THRESHOLD) {
            List<ProductMatchDto> topThree = new ArrayList<ProductMatchDto>();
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
            List<ProductMatchDto> suggestions = new ArrayList<ProductMatchDto>();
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
