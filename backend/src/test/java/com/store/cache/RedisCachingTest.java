package com.store.cache;

import com.store.dto.*;
import com.store.entity.Product;
import com.store.enums.MovementType;
import com.store.enums.Unit;
import com.store.repository.ProductImageRepository;
import com.store.repository.ProductRepository;
import com.store.repository.SaleRepository;
import com.store.repository.StockMovementRepository;
import com.store.repository.UserRepository;
import com.store.service.InventoryService;
import com.store.service.PriceHistoryService;
import com.store.service.ProductService;
import com.store.service.SaleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RedisCachingTest {

    private ObjectMapper objectMapper;
    private Map<String, String> fakeRedisStore;
    private Map<String, Long> fakeRedisExpiry;
    private StringRedisTemplate mockRedisTemplate;
    private ValueOperations<String, String> mockValueOps;
    private ProductRepository productRepository;
    private ProductImageRepository productImageRepository;

    private Product bread;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        fakeRedisStore = new HashMap<String, String>();
        fakeRedisExpiry = new HashMap<String, Long>();

        mockRedisTemplate = Mockito.mock(StringRedisTemplate.class);
        mockValueOps = Mockito.mock(ValueOperations.class);
        when(mockRedisTemplate.opsForValue()).thenReturn(mockValueOps);

        when(mockValueOps.get(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            Long exp = fakeRedisExpiry.get(key);
            if (exp != null && System.currentTimeMillis() > exp) {
                fakeRedisStore.remove(key);
                fakeRedisExpiry.remove(key);
                return null;
            }
            return fakeRedisStore.get(key);
        });

        doAnswer(inv -> {
            String key = inv.getArgument(0);
            String val = inv.getArgument(1);
            Duration ttl = inv.getArgument(2);
            fakeRedisStore.put(key, val);
            fakeRedisExpiry.put(key, System.currentTimeMillis() + ttl.toMillis());
            return null;
        }).when(mockValueOps).set(anyString(), anyString(), any(Duration.class));

        when(mockRedisTemplate.delete(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return fakeRedisStore.remove(key) != null;
        });

        when(mockRedisTemplate.scan(any(ScanOptions.class))).thenAnswer(inv -> {
            ScanOptions opts = inv.getArgument(0);
            String pattern = opts.getPattern();
            String prefix = pattern != null ? pattern.replace("*", "") : "";
            List<String> matched = new ArrayList<String>();
            for (String k : new ArrayList<String>(fakeRedisStore.keySet())) {
                if (k.startsWith(prefix)) {
                    matched.add(k);
                }
            }
            Iterator<String> iter = matched.iterator();
            @SuppressWarnings("unchecked")
            Cursor<String> cursor = Mockito.mock(Cursor.class);
            when(cursor.hasNext()).thenAnswer(i -> iter.hasNext());
            when(cursor.next()).thenAnswer(i -> iter.next());
            doNothing().when(cursor).close();
            return cursor;
        });

        when(mockRedisTemplate.delete(anyCollection())).thenAnswer(inv -> {
            Collection<String> keys = inv.getArgument(0);
            long count = 0;
            for (String k : keys) {
                if (fakeRedisStore.remove(k) != null) {
                    count++;
                }
            }
            return count;
        });

        productRepository = Mockito.mock(ProductRepository.class);
        productImageRepository = Mockito.mock(ProductImageRepository.class);

        bread = Product.builder()
                .id(123L)
                .name("Milk Bread")
                .sellingPrice(new BigDecimal("45.00"))
                .stockQuantity(new BigDecimal("20"))
                .unit(Unit.PACK)
                .active(true)
                .build();
    }

    private ObjectProvider<StringRedisTemplate> providerOf(StringRedisTemplate tpl) {
        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = Mockito.mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(tpl);
        return provider;
    }

    @Test
    void cacheMissQueriesDb_AndCacheHitAvoidsRepeatedDbLookup() {
        RedisStoreCacheService cache = new RedisStoreCacheService(providerOf(mockRedisTemplate), objectMapper, true);
        CacheInvalidationService invalidation = new CacheInvalidationService(cache);
        ProductService productService = new ProductService(
                productRepository, null, productImageRepository, cache, invalidation);

        when(productRepository.findByIdAndActiveTrue(123L)).thenReturn(Optional.of(bread));

        // 1. Cache miss -> hits PostgreSQL
        ProductResponse first = productService.getProduct(123L);
        assertEquals("Milk Bread", first.getName());
        verify(productRepository, times(1)).findByIdAndActiveTrue(123L);

        // 2. Cache hit -> does NOT query PostgreSQL again
        ProductResponse second = productService.getProduct(123L);
        assertEquals("Milk Bread", second.getName());
        verify(productRepository, times(1)).findByIdAndActiveTrue(123L);
    }

    @Test
    void expiredCacheFetchesFreshData() {
        RedisStoreCacheService cache = new RedisStoreCacheService(providerOf(mockRedisTemplate), objectMapper, true);
        CacheInvalidationService invalidation = new CacheInvalidationService(cache);
        ProductService productService = new ProductService(
                productRepository, null, productImageRepository, cache, invalidation);

        when(productRepository.findByIdAndActiveTrue(123L)).thenReturn(Optional.of(bread));
        productService.getProduct(123L);

        // Simulate TTL expiration
        fakeRedisExpiry.put("product:123", System.currentTimeMillis() - 1000L);
        bread.setSellingPrice(new BigDecimal("49.00"));

        ProductResponse refreshed = productService.getProduct(123L);
        assertEquals(new BigDecimal("49.00"), refreshed.getSellingPrice());
        verify(productRepository, times(2)).findByIdAndActiveTrue(123L);
    }

    @Test
    void productPriceAndStockUpdatesInvalidateCache() {
        RedisStoreCacheService cache = new RedisStoreCacheService(providerOf(mockRedisTemplate), objectMapper, true);
        CacheInvalidationService invalidation = new CacheInvalidationService(cache);
        ProductService productService = new ProductService(
                productRepository, null, productImageRepository, cache, invalidation);

        when(productRepository.findByIdAndActiveTrue(123L)).thenReturn(Optional.of(bread));
        when(productRepository.findByIdForUpdate(123L)).thenReturn(Optional.of(bread));
        when(productRepository.save(any(Product.class))).thenReturn(bread);

        // Populate cache
        productService.getProduct(123L);
        assertTrue(fakeRedisStore.containsKey("product:123"));

        // Product update evicts cache
        ProductRequest updateReq = ProductRequest.builder()
                .name("Milk Bread Updated")
                .sellingPrice(new BigDecimal("46.00"))
                .unit(Unit.PACK)
                .build();
        productService.updateProduct(123L, updateReq);
        assertFalse(fakeRedisStore.containsKey("product:123"));

        // Repopulate and test PriceHistoryService eviction
        productService.getProduct(123L);
        assertTrue(fakeRedisStore.containsKey("product:123"));

        PriceHistoryService priceService = new PriceHistoryService(
                Mockito.mock(com.store.repository.PriceHistoryRepository.class),
                productRepository,
                Mockito.mock(UserRepository.class),
                invalidation);
        PriceUpdateRequest priceReq = new PriceUpdateRequest();
        priceReq.setNewPrice(new BigDecimal("50.00"));
        priceService.updatePrice(123L, priceReq, "Admin");
        assertFalse(fakeRedisStore.containsKey("product:123"));

        // Repopulate and test InventoryService eviction
        productService.getProduct(123L);
        assertTrue(fakeRedisStore.containsKey("product:123"));

        InventoryService inventoryService = new InventoryService(
                productRepository,
                Mockito.mock(StockMovementRepository.class),
                Mockito.mock(UserRepository.class),
                invalidation);
        InventoryAdjustRequest adjReq = new InventoryAdjustRequest();
        adjReq.setProductId(123L);
        adjReq.setQuantity(new BigDecimal("5"));
        adjReq.setMovementType(MovementType.PURCHASE);
        inventoryService.adjustStock(adjReq);
        assertFalse(fakeRedisStore.containsKey("product:123"));
    }

    @Test
    void redisUnavailable_FallsBackToPostgres_WithoutCrashing() {
        when(mockValueOps.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis down"));
        doThrow(new RedisConnectionFailureException("Redis down"))
                .when(mockValueOps).set(anyString(), anyString(), any(Duration.class));

        RedisStoreCacheService cache = new RedisStoreCacheService(providerOf(mockRedisTemplate), objectMapper, true);
        CacheInvalidationService invalidation = new CacheInvalidationService(cache);
        ProductService productService = new ProductService(
                productRepository, null, productImageRepository, cache, invalidation);

        when(productRepository.findByIdAndActiveTrue(123L)).thenReturn(Optional.of(bread));

        ProductResponse res = productService.getProduct(123L);
        assertEquals("Milk Bread", res.getName());
        assertEquals(new BigDecimal("45.00"), res.getSellingPrice());
    }

    @Test
    void redisDisabled_BypassesCacheAndUsesPostgresDirectly() {
        RedisStoreCacheService cache = new RedisStoreCacheService(providerOf(mockRedisTemplate), objectMapper, false);
        assertFalse(cache.isEnabled());

        CacheInvalidationService invalidation = new CacheInvalidationService(cache);
        ProductService productService = new ProductService(
                productRepository, null, productImageRepository, cache, invalidation);

        when(productRepository.findByIdAndActiveTrue(123L)).thenReturn(Optional.of(bread));
        productService.getProduct(123L);
        productService.getProduct(123L);

        verify(productRepository, times(2)).findByIdAndActiveTrue(123L);
        verifyNoInteractions(mockValueOps);
    }

    @Test
    void billingAlwaysUsesCurrentPostgresPrice_EvenIfRedisHasStalePrice() {
        // Put stale price (1.00) in Redis for product:123
        fakeRedisStore.put("product:123", "{\"id\":123,\"name\":\"Milk Bread\",\"sellingPrice\":1.00}");
        fakeRedisExpiry.put("product:123", System.currentTimeMillis() + 60000);

        RedisStoreCacheService cache = new RedisStoreCacheService(providerOf(mockRedisTemplate), objectMapper, true);
        CacheInvalidationService invalidation = new CacheInvalidationService(cache);

        SaleRepository saleRepo = Mockito.mock(SaleRepository.class);
        when(saleRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(productRepository.findByIdForUpdate(123L)).thenReturn(Optional.of(bread));
        when(productRepository.save(any(Product.class))).thenReturn(bread);

        SaleService saleService = new SaleService(
                saleRepo, productRepository, Mockito.mock(StockMovementRepository.class),
                Mockito.mock(UserRepository.class), invalidation);

        SaleItemRequest item = new SaleItemRequest();
        item.setProductId(123L);
        item.setQuantity(new BigDecimal("2"));
        SaleRequest saleReq = new SaleRequest();
        saleReq.setItems(List.of(item));

        SaleResponse response = saleService.createSale(saleReq);
        // Must charge 2 * 45.00 = 90.00 from PostgreSQL, NOT stale 1.00 from Redis!
        assertEquals(new BigDecimal("90.00"), response.getFinalAmount());
        assertFalse(fakeRedisStore.containsKey("product:123"));
    }

    @Test
    void cacheInvalidationHappensOnlyAfterCommit_NotOnRollback() {
        RedisStoreCacheService cache = new RedisStoreCacheService(providerOf(mockRedisTemplate), objectMapper, true);
        fakeRedisStore.put("product:123", "{\"id\":123}");

        CacheInvalidationService.AfterCommitCacheEviction sync =
                new CacheInvalidationService.AfterCommitCacheEviction(
                        cache, List.of("product:123"), List.of("product-search:*"));

        // Before commit -> key must still exist
        assertTrue(fakeRedisStore.containsKey("product:123"));

        // Simulate afterCompletion(STATUS_ROLLED_BACK) -> afterCommit() is NOT called
        sync.afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
        assertTrue(fakeRedisStore.containsKey("product:123"));

        // Simulate commit -> afterCommit() IS called -> key evicted
        sync.afterCommit();
        assertFalse(fakeRedisStore.containsKey("product:123"));
    }
}
