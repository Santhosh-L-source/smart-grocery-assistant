package com.store.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.store.cache.CacheInvalidationService;
import com.store.cache.StoreCacheService;
import com.store.dto.ProductRequest;
import com.store.dto.ProductResponse;
import com.store.entity.Product;
import com.store.entity.ProductImage;
import com.store.exception.DuplicateResourceException;
import com.store.exception.ResourceNotFoundException;
import com.store.repository.ProductImageRepository;
import com.store.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductRecognitionService recognitionService;
    private final ProductImageRepository productImageRepository;
    private final StoreCacheService cacheService;
    private final CacheInvalidationService cacheInvalidationService;

    @Value("${store.cache.ttl.products-seconds:300}")
    private long productsTtlSeconds = 300L;

    @Value("${store.cache.ttl.product-search-seconds:120}")
    private long searchTtlSeconds = 120L;

    @Value("${store.cache.ttl.categories-seconds:1800}")
    private long categoriesTtlSeconds = 1800L;

    public ProductService(ProductRepository productRepository) {
        this(productRepository, null, null, null, null);
    }

    public ProductService(ProductRepository productRepository, ProductRecognitionService recognitionService) {
        this(productRepository, recognitionService, null, null, null);
    }

    @Autowired
    public ProductService(
            ProductRepository productRepository,
            ProductRecognitionService recognitionService,
            ProductImageRepository productImageRepository,
            StoreCacheService cacheService,
            CacheInvalidationService cacheInvalidationService) {
        this.productRepository = productRepository;
        this.recognitionService = recognitionService;
        this.productImageRepository = productImageRepository;
        this.cacheService = cacheService;
        this.cacheInvalidationService = cacheInvalidationService;
    }

    public static class CachedProductPage {
        private List<ProductResponse> content;
        private long totalElements;

        public CachedProductPage() {
        }

        public CachedProductPage(List<ProductResponse> content, long totalElements) {
            this.content = content;
            this.totalElements = totalElements;
        }

        public List<ProductResponse> getContent() {
            return content;
        }

        public void setContent(List<ProductResponse> content) {
            this.content = content;
        }

        public long getTotalElements() {
            return totalElements;
        }

        public void setTotalElements(long totalElements) {
            this.totalElements = totalElements;
        }
    }

    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        validateUniqueness(request, null);

        Product product = Product.builder()
                .name(request.getName())
                .brand(request.getBrand())
                .category(request.getCategory())
                .description(request.getDescription())
                .barcode(request.getBarcode())
                .qrCode(request.getQrCode())
                .sellingPrice(request.getSellingPrice())
                .stockQuantity(request.getStockQuantity() != null ? request.getStockQuantity() : BigDecimal.ZERO)
                .unit(request.getUnit())
                .imageUrl(request.getImageUrl())
                .active(true)
                .build();

        Product saved = productRepository.save(product);

        if (recognitionService != null && request.getImageUrl() != null && request.getImageUrl().startsWith("data:image")) {
            try {
                recognitionService.addReferenceImage(saved.getId(), request.getImageUrl(), true);
            } catch (Exception ignored) {
            }
        }

        if (cacheInvalidationService != null) {
            cacheInvalidationService.evictProductAfterCommit(saved.getId());
        }

        return toResponse(saved);
    }

    @Transactional
    public ProductResponse updateProduct(Long id, ProductRequest request) {
        Optional<Product> opt = productRepository.findByIdAndActiveTrue(id);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", id);
        }
        Product product = opt.get();

        validateUniqueness(request, id);

        product.setName(request.getName());
        product.setBrand(request.getBrand());
        product.setCategory(request.getCategory());
        product.setDescription(request.getDescription());
        product.setBarcode(request.getBarcode());
        product.setQrCode(request.getQrCode());
        product.setSellingPrice(request.getSellingPrice());
        if (request.getStockQuantity() != null) {
            product.setStockQuantity(request.getStockQuantity());
        }
        product.setUnit(request.getUnit());
        if (request.getImageUrl() != null && !request.getImageUrl().startsWith("data:image")) {
            product.setImageUrl(request.getImageUrl());
        }

        Product saved = productRepository.save(product);

        if (recognitionService != null && request.getImageUrl() != null && request.getImageUrl().startsWith("data:image")) {
            try {
                recognitionService.addReferenceImage(saved.getId(), request.getImageUrl(), true);
            } catch (Exception ignored) {
            }
        }

        if (cacheInvalidationService != null) {
            cacheInvalidationService.evictProductAfterCommit(saved.getId());
        }

        return toResponse(saved);
    }

    @Transactional
    public void deactivateProduct(Long id) {
        Optional<Product> opt = productRepository.findByIdAndActiveTrue(id);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", id);
        }
        Product product = opt.get();
        product.setActive(false);
        productRepository.save(product);

        if (cacheInvalidationService != null) {
            cacheInvalidationService.evictProductAfterCommit(id);
        }
    }

    @Transactional
    public ProductResponse reactivateProduct(Long id) {
        Optional<Product> opt = productRepository.findById(id);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", id);
        }
        Product product = opt.get();
        product.setActive(true);
        Product saved = productRepository.save(product);

        if (cacheInvalidationService != null) {
            cacheInvalidationService.evictProductAfterCommit(id);
        }

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(Long id) {
        String cacheKey = "product:" + id;
        if (cacheService != null && cacheService.isEnabled()) {
            ProductResponse cached = cacheService.get(cacheKey, ProductResponse.class);
            if (cached != null) {
                return cached;
            }
        }

        Optional<Product> opt = productRepository.findByIdAndActiveTrue(id);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "id", id);
        }
        ProductResponse response = toResponse(opt.get());

        if (cacheService != null && cacheService.isEnabled()) {
            cacheService.put(cacheKey, response, productsTtlSeconds);
        }
        return response;
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> getAllProducts(Pageable pageable) {
        Page<Product> page = productRepository.findByActiveTrue(pageable);
        List<ProductResponse> list = toResponseBatch(page.getContent());
        return new PageImpl<ProductResponse>(list, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> getAllProductsAdmin(Pageable pageable) {
        Page<Product> page = productRepository.findAll(pageable);
        List<ProductResponse> list = toResponseBatch(page.getContent());
        return new PageImpl<ProductResponse>(list, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> searchProducts(String query, Pageable pageable) {
        String normalized = normalizeSearchQuery(query);
        String cacheKey = "product-search:" + normalized + ":p" + pageable.getPageNumber() + ":s" + pageable.getPageSize();

        if (cacheService != null && cacheService.isEnabled()) {
            CachedProductPage cached = cacheService.get(cacheKey, CachedProductPage.class);
            if (cached != null && cached.getContent() != null) {
                return new PageImpl<ProductResponse>(cached.getContent(), pageable, cached.getTotalElements());
            }
        }

        Page<Product> page = productRepository.search(query, pageable);
        List<ProductResponse> list = toResponseBatch(page.getContent());

        if (cacheService != null && cacheService.isEnabled()) {
            cacheService.put(cacheKey, new CachedProductPage(list, page.getTotalElements()), searchTtlSeconds);
        }
        return new PageImpl<ProductResponse>(list, pageable, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public List<String> getAllCategories() {
        String cacheKey = "product-categories:all";
        if (cacheService != null && cacheService.isEnabled()) {
            List<String> cached = cacheService.get(cacheKey, new TypeReference<List<String>>() {});
            if (cached != null) {
                return cached;
            }
        }

        List<String> categories = productRepository.findDistinctActiveCategories();
        if (cacheService != null && cacheService.isEnabled()) {
            cacheService.put(cacheKey, categories, categoriesTtlSeconds);
        }
        return categories;
    }

    @Transactional(readOnly = true)
    public ProductResponse getByBarcode(String barcode) {
        Optional<Product> opt = productRepository.findByBarcodeAndActiveTrue(barcode);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "barcode", barcode);
        }
        return toResponse(opt.get());
    }

    @Transactional(readOnly = true)
    public ProductResponse getByQrCode(String qrCode) {
        Optional<Product> opt = productRepository.findByQrCodeAndActiveTrue(qrCode);
        if (!opt.isPresent()) {
            throw new ResourceNotFoundException("Product", "qrCode", qrCode);
        }
        return toResponse(opt.get());
    }

    private String normalizeSearchQuery(String query) {
        if (query == null) {
            return "";
        }
        return query.trim().toLowerCase().replaceAll("\\s+", " ");
    }

    private void validateUniqueness(ProductRequest request, Long excludeId) {
        if (request.getBarcode() != null && !request.getBarcode().trim().isEmpty()) {
            boolean exists = excludeId == null
                    ? productRepository.existsByBarcodeAndActiveTrue(request.getBarcode().trim())
                    : productRepository.existsByBarcodeAndIdNotAndActiveTrue(request.getBarcode().trim(), excludeId);
            if (exists) {
                throw new DuplicateResourceException(
                        "A product with barcode '" + request.getBarcode() + "' already exists");
            }
        }
        if (request.getQrCode() != null && !request.getQrCode().trim().isEmpty()) {
            boolean exists = excludeId == null
                    ? productRepository.existsByQrCodeAndActiveTrue(request.getQrCode().trim())
                    : productRepository.existsByQrCodeAndIdNotAndActiveTrue(request.getQrCode().trim(), excludeId);
            if (exists) {
                throw new DuplicateResourceException(
                        "A product with QR code '" + request.getQrCode() + "' already exists");
            }
        }
    }

    private List<ProductResponse> toResponseBatch(List<Product> products) {
        if (products.isEmpty()) {
            return new ArrayList<ProductResponse>();
        }

        Map<Long, Long> primaryImageIdMap = new HashMap<Long, Long>();
        Map<Long, Integer> imageCountMap = new HashMap<Long, Integer>();

        if (productImageRepository != null) {
            List<Long> productIds = new ArrayList<Long>();
            for (Product p : products) {
                if (p.getId() != null) {
                    productIds.add(p.getId());
                }
            }
            if (!productIds.isEmpty()) {
                List<Object[]> rows = productImageRepository.findApprovedIdsByProductIdIn(productIds);
                for (Object[] row : rows) {
                    Long pid = (Long) row[0];
                    Long imgId = (Long) row[1];
                    imageCountMap.merge(pid, 1, Integer::sum);
                    if (!primaryImageIdMap.containsKey(pid)) {
                        primaryImageIdMap.put(pid, imgId);
                    }
                }
            }
        }

        List<ProductResponse> responses = new ArrayList<ProductResponse>();
        for (Product product : products) {
            responses.add(ProductResponse.builder()
                    .id(product.getId())
                    .name(product.getName())
                    .brand(product.getBrand())
                    .category(product.getCategory())
                    .description(product.getDescription())
                    .barcode(product.getBarcode())
                    .qrCode(product.getQrCode())
                    .sellingPrice(product.getSellingPrice())
                    .stockQuantity(product.getStockQuantity())
                    .unit(product.getUnit())
                    .imageUrl(product.getImageUrl())
                    .primaryImageId(primaryImageIdMap.get(product.getId()))
                    .imageCount(imageCountMap.getOrDefault(product.getId(), 0))
                    .active(product.isActive())
                    .createdAt(product.getCreatedAt())
                    .updatedAt(product.getUpdatedAt())
                    .build());
        }
        return responses;
    }

    private ProductResponse toResponse(Product product) {
        Long primaryImageId = null;
        int imageCount = 0;

        if (productImageRepository != null && product.getId() != null) {
            imageCount = productImageRepository.countByProductIdAndApprovedTrue(product.getId());
            if (imageCount > 0) {
                Optional<ProductImage> primaryOpt = productImageRepository
                        .findFirstByProductIdAndApprovedTrueOrderByIsPrimaryDescCreatedAtAsc(product.getId());
                if (primaryOpt.isPresent()) {
                    primaryImageId = primaryOpt.get().getId();
                }
            }
        }

        return ProductResponse.builder()
                .id(product.getId())
                .name(product.getName())
                .brand(product.getBrand())
                .category(product.getCategory())
                .description(product.getDescription())
                .barcode(product.getBarcode())
                .qrCode(product.getQrCode())
                .sellingPrice(product.getSellingPrice())
                .stockQuantity(product.getStockQuantity())
                .unit(product.getUnit())
                .imageUrl(product.getImageUrl())
                .primaryImageId(primaryImageId)
                .imageCount(imageCount)
                .active(product.isActive())
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .build();
    }
}
