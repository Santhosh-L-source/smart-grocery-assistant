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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductRecognitionService recognitionService;
    private final ProductImageRepository productImageRepository;
    private final StoreCacheService cacheService;
    private final CacheInvalidationService cacheInvalidationService;
    private final ProductTranslationService productTranslationService;

    @Value("${store.cache.ttl.products-seconds:300}")
    private long productsTtlSeconds = 300L;

    @Value("${store.cache.ttl.product-search-seconds:120}")
    private long searchTtlSeconds = 120L;

    @Value("${store.cache.ttl.categories-seconds:1800}")
    private long categoriesTtlSeconds = 1800L;

    public ProductService(ProductRepository productRepository) {
        this(productRepository, null, null, null, null, null);
    }

    public ProductService(ProductRepository productRepository, ProductRecognitionService recognitionService) {
        this(productRepository, recognitionService, null, null, null, null);
    }

    public ProductService(
            ProductRepository productRepository,
            ProductRecognitionService recognitionService,
            ProductImageRepository productImageRepository,
            StoreCacheService cacheService,
            CacheInvalidationService cacheInvalidationService) {
        this(productRepository, recognitionService, productImageRepository, cacheService, cacheInvalidationService, null);
    }

    @Autowired
    public ProductService(
            ProductRepository productRepository,
            ProductRecognitionService recognitionService,
            ProductImageRepository productImageRepository,
            StoreCacheService cacheService,
            CacheInvalidationService cacheInvalidationService,
            ProductTranslationService productTranslationService) {
        this.productRepository = productRepository;
        this.recognitionService = recognitionService;
        this.productImageRepository = productImageRepository;
        this.cacheService = cacheService;
        this.cacheInvalidationService = cacheInvalidationService;
        this.productTranslationService = productTranslationService;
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
        String resolvedNameTa = resolveTamilName(request.getName(), request.getNameTa());

        Product product = Product.builder()
                .name(request.getName())
                .nameTa(resolvedNameTa)
                .brand(request.getBrand())
                .category(request.getCategory())
                .description(request.getDescription())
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

        product.setName(request.getName());
        product.setNameTa(resolveTamilName(request.getName(), request.getNameTa()));
        product.setBrand(request.getBrand());
        product.setCategory(request.getCategory());
        product.setDescription(request.getDescription());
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
        List<ProductResponse> list;
        long totalElements;

        if (!page.getContent().isEmpty() || normalized.isEmpty()) {
            list = toResponseBatch(page.getContent());
            totalElements = page.getTotalElements();
        } else {
            List<Product> fuzzyMatches = fuzzySearchActiveProducts(normalized);
            totalElements = fuzzyMatches.size();
            int start = (int) Math.min((long) pageable.getPageNumber() * pageable.getPageSize(), totalElements);
            int end = (int) Math.min((long) start + pageable.getPageSize(), totalElements);
            List<Product> pageSlice = fuzzyMatches.subList(start, end);
            list = toResponseBatch(pageSlice);
        }

        if (cacheService != null && cacheService.isEnabled()) {
            cacheService.put(cacheKey, new CachedProductPage(list, totalElements), searchTtlSeconds);
        }
        return new PageImpl<ProductResponse>(list, pageable, totalElements);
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

    private String normalizeSearchQuery(String query) {
        if (query == null) {
            return "";
        }
        return query.trim().toLowerCase().replaceAll("\\s+", " ");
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
                    .nameTa(product.getNameTa())
                    .brand(product.getBrand())
                    .category(product.getCategory())
                    .description(product.getDescription())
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
                .nameTa(product.getNameTa())
                .brand(product.getBrand())
                .category(product.getCategory())
                .description(product.getDescription())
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

    private String resolveTamilName(String englishName, String requestedNameTa) {
        if (requestedNameTa != null && !requestedNameTa.isBlank()) {
            return requestedNameTa.trim();
        }
        if (productTranslationService != null) {
            return productTranslationService.translateToTamil(englishName);
        }
        return null;
    }

    private List<Product> fuzzySearchActiveProducts(String normalizedQuery) {
        Page<Product> activePage = productRepository.findByActiveTrue(PageRequest.of(0, 200));
        List<Product> allActive = activePage != null ? activePage.getContent() : new ArrayList<Product>();
        List<ScoredProduct> scored = new ArrayList<ScoredProduct>();

        for (Product product : allActive) {
            double best = computeProductSimilarity(normalizedQuery, product);
            if (best >= 0.45) {
                scored.add(new ScoredProduct(product, best));
            }
        }

        Collections.sort(scored, new ScoredProductComparator());

        List<Product> result = new ArrayList<Product>(scored.size());
        for (ScoredProduct sp : scored) {
            result.add(sp.product);
        }
        return result;
    }

    private double computeProductSimilarity(String query, Product product) {
        double best = 0.0;
        if (product.getName() != null) {
            best = Math.max(best, compareWithTokens(query, product.getName()));
        }
        if (product.getNameTa() != null) {
            best = Math.max(best, compareWithTokens(query, product.getNameTa()));
        }
        if (product.getBrand() != null) {
            best = Math.max(best, pairSimilarity(query, product.getBrand()));
        }
        return best;
    }

    private double compareWithTokens(String query, String candidate) {
        double best = pairSimilarity(query, candidate);
        String[] tokens = candidate.trim().toLowerCase(Locale.ROOT).split("[\\s\\-_]+");
        for (String token : tokens) {
            if (!token.isEmpty()) {
                best = Math.max(best, pairSimilarity(query, token));
            }
        }
        return best;
    }

    private double pairSimilarity(String aRaw, String bRaw) {
        String a = aRaw.trim().toLowerCase(Locale.ROOT);
        String b = bRaw.trim().toLowerCase(Locale.ROOT);
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        if (b.contains(a) || a.contains(b)) {
            return 0.92;
        }

        double rawSim = editSimilarity(a, b);
        String skA = phoneticSkeleton(a);
        String skB = phoneticSkeleton(b);
        double skSim = editSimilarity(skA, skB);
        if (!skA.isEmpty() && !skB.isEmpty() && (skB.contains(skA) || skA.contains(skB))) {
            skSim = Math.max(skSim, 0.88);
        }
        return Math.max(rawSim, skSim);
    }

    private String phoneticSkeleton(String input) {
        String s = input.toLowerCase(Locale.ROOT).trim();
        // Normalize common English & Tanglish speech-to-text spelling variations
        s = s.replace("ew", "u")
                .replace("oo", "u")
                .replace("ou", "u")
                .replace("ee", "i")
                .replace("ea", "i")
                .replace("ai", "a")
                .replace("aa", "a")
                .replace("ph", "f")
                .replace("ck", "k")
                .replace("c", "k")
                .replace("q", "k")
                .replace("z", "s")
                .replace("sh", "s")
                .replace("th", "t")
                .replace("dh", "d")
                .replace("bh", "b")
                .replace("gh", "g")
                .replace("zh", "l")
                .replace("w", "v");

        // Collapse consecutive duplicate characters & strip spaces/punctuation
        StringBuilder sb = new StringBuilder();
        char prev = '\0';
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (Character.isLetterOrDigit(ch)) {
                if (ch != prev) {
                    sb.append(ch);
                    prev = ch;
                }
            }
        }
        return sb.toString();
    }

    private double editSimilarity(String a, String b) {
        int maxLen = Math.max(a.length(), b.length());
        if (maxLen == 0) {
            return 1.0;
        }
        int dist = levenshteinDistance(a, b);
        return 1.0 - ((double) dist / maxLen);
    }

    private int levenshteinDistance(String a, String b) {
        int n = a.length();
        int m = b.length();
        int[] prev = new int[m + 1];
        int[] curr = new int[m + 1];
        for (int j = 0; j <= m; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= n; i++) {
            curr[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                int del = prev[j] + 1;
                int ins = curr[j - 1] + 1;
                int sub = prev[j - 1] + cost;
                curr[j] = Math.min(del, Math.min(ins, sub));
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[m];
    }

    private static class ScoredProduct {
        private final Product product;
        private final double score;

        private ScoredProduct(Product product, double score) {
            this.product = product;
            this.score = score;
        }
    }

    private static class ScoredProductComparator implements Comparator<ScoredProduct> {
        @Override
        public int compare(ScoredProduct a, ScoredProduct b) {
            return Double.compare(b.score, a.score);
        }
    }
}
