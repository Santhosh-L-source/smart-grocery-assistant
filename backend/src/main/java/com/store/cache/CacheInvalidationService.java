package com.store.cache;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class CacheInvalidationService {

    private final StoreCacheService cacheService;
    private final AtomicLong recognitionIndexVersion = new AtomicLong(1L);

    public CacheInvalidationService(StoreCacheService cacheService) {
        this.cacheService = cacheService;
    }

    public static class AfterCommitCacheEviction implements TransactionSynchronization {
        private final StoreCacheService cacheService;
        private final List<String> exactKeys;
        private final List<String> patterns;

        public AfterCommitCacheEviction(StoreCacheService cacheService, List<String> exactKeys, List<String> patterns) {
            this.cacheService = cacheService;
            this.exactKeys = exactKeys;
            this.patterns = patterns;
        }

        @Override
        public void afterCommit() {
            executeEviction(cacheService, exactKeys, patterns);
        }
    }

    private static void executeEviction(StoreCacheService cacheService, List<String> exactKeys, List<String> patterns) {
        if (exactKeys != null) {
            for (String key : exactKeys) {
                cacheService.evict(key);
            }
        }
        if (patterns != null) {
            for (String pattern : patterns) {
                cacheService.evictByPattern(pattern);
            }
        }
    }

    private void scheduleEviction(List<String> exactKeys, List<String> patterns) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new AfterCommitCacheEviction(cacheService, exactKeys, patterns)
            );
        } else {
            executeEviction(cacheService, exactKeys, patterns);
        }
    }

    public void evictProductAfterCommit(Long productId) {
        List<String> keys = new ArrayList<String>();
        if (productId != null) {
            keys.add("product:" + productId);
        }
        keys.add("product-categories:all");

        List<String> patterns = new ArrayList<String>();
        patterns.add("product-search:*");

        scheduleEviction(keys, patterns);
    }

    public void evictStockChangeAfterCommit(Long productId) {
        List<String> keys = new ArrayList<String>();
        if (productId != null) {
            keys.add("product:" + productId);
        }

        List<String> patterns = new ArrayList<String>();
        patterns.add("product-search:*");
        patterns.add("dashboard-summary:*");

        scheduleEviction(keys, patterns);
    }

    public void evictSaleAfterCommit(List<Long> productIds, LocalDate saleDate) {
        List<String> keys = new ArrayList<String>();
        if (productIds != null) {
            for (Long pid : productIds) {
                if (pid != null) {
                    keys.add("product:" + pid);
                }
            }
        }
        if (saleDate != null) {
            keys.add("dashboard-summary:" + saleDate.toString());
        }

        List<String> patterns = new ArrayList<String>();
        patterns.add("product-search:*");

        scheduleEviction(keys, patterns);
    }

    public long bumpRecognitionIndexVersion() {
        long version = recognitionIndexVersion.incrementAndGet();
        if (cacheService != null && cacheService.isEnabled()) {
            cacheService.put("recognition:index-version", version, 86400);
        }
        return version;
    }

    public long getRecognitionIndexVersion() {
        if (cacheService != null && cacheService.isEnabled()) {
            Long cached = cacheService.get("recognition:index-version", Long.class);
            if (cached != null) {
                recognitionIndexVersion.set(cached);
                return cached;
            }
        }
        return recognitionIndexVersion.get();
    }
}
