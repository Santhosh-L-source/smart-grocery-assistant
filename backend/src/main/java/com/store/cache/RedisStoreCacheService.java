package com.store.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class RedisStoreCacheService implements StoreCacheService {

    private static final Logger log = LoggerFactory.getLogger(RedisStoreCacheService.class);

    private static final int CIRCUIT_BREAKER_THRESHOLD = 5;
    private static final long CIRCUIT_BREAKER_RESET_MS = 30_000;
    private static final int SCAN_BATCH_SIZE = 100;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final boolean redisEnabled;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong circuitOpenedAt = new AtomicLong(0);

    public RedisStoreCacheService(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            ObjectMapper objectMapper,
            @Value("${store.redis.enabled:true}") boolean redisEnabled) {
        StringRedisTemplate tpl = null;
        if (redisEnabled) {
            try {
                tpl = redisTemplateProvider.getIfAvailable();
            } catch (Exception ex) {
                log.warn("Redis template unavailable, caching disabled with PostgreSQL fallback: {}", ex.getMessage());
            }
        }
        this.redisTemplate = tpl;
        this.objectMapper = objectMapper;
        this.redisEnabled = redisEnabled;
    }

    @Override
    public boolean isEnabled() {
        return redisEnabled && redisTemplate != null;
    }

    private boolean isCircuitOpen() {
        if (consecutiveFailures.get() < CIRCUIT_BREAKER_THRESHOLD) {
            return false;
        }
        long openedAt = circuitOpenedAt.get();
        if (openedAt > 0 && System.currentTimeMillis() - openedAt > CIRCUIT_BREAKER_RESET_MS) {
            consecutiveFailures.set(0);
            circuitOpenedAt.set(0);
            log.info("Redis circuit breaker reset — attempting reconnection");
            return false;
        }
        return true;
    }

    private void recordSuccess() {
        if (consecutiveFailures.get() > 0) {
            consecutiveFailures.set(0);
            circuitOpenedAt.set(0);
        }
    }

    private void recordFailure(String operation, String key, Exception ex) {
        int failures = consecutiveFailures.incrementAndGet();
        if (failures == CIRCUIT_BREAKER_THRESHOLD) {
            circuitOpenedAt.set(System.currentTimeMillis());
            log.error("Redis circuit breaker OPEN after {} consecutive failures — skipping Redis for {}ms",
                    failures, CIRCUIT_BREAKER_RESET_MS);
        }
        log.warn("Redis {} failed for '{}' (failure #{}/{}): {}",
                operation, key, failures, CIRCUIT_BREAKER_THRESHOLD, ex.getMessage());
    }

    @Override
    public <T> T get(String key, Class<T> type) {
        if (!isEnabled() || key == null || isCircuitOpen()) {
            return null;
        }
        try {
            String raw = redisTemplate.opsForValue().get(key);
            if (raw == null) {
                recordSuccess();
                return null;
            }
            recordSuccess();
            return objectMapper.readValue(raw, type);
        } catch (Exception ex) {
            recordFailure("GET", key, ex);
            return null;
        }
    }

    @Override
    public <T> T get(String key, TypeReference<T> typeRef) {
        if (!isEnabled() || key == null || isCircuitOpen()) {
            return null;
        }
        try {
            String raw = redisTemplate.opsForValue().get(key);
            if (raw == null) {
                recordSuccess();
                return null;
            }
            recordSuccess();
            return objectMapper.readValue(raw, typeRef);
        } catch (Exception ex) {
            recordFailure("GET", key, ex);
            return null;
        }
    }

    @Override
    public void put(String key, Object value, long ttlSeconds) {
        if (!isEnabled() || key == null || value == null || ttlSeconds <= 0 || isCircuitOpen()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, json, Duration.ofSeconds(ttlSeconds));
            recordSuccess();
        } catch (Exception ex) {
            recordFailure("PUT", key, ex);
        }
    }

    @Override
    public void evict(String key) {
        if (!isEnabled() || key == null || isCircuitOpen()) {
            return;
        }
        try {
            redisTemplate.delete(key);
            recordSuccess();
        } catch (Exception ex) {
            recordFailure("EVICT", key, ex);
        }
    }

    @Override
    public void evictByPattern(String pattern) {
        if (!isEnabled() || pattern == null || isCircuitOpen()) {
            return;
        }
        try {
            ScanOptions scanOptions = ScanOptions.scanOptions()
                    .match(pattern)
                    .count(SCAN_BATCH_SIZE)
                    .build();

            List<String> batch = new ArrayList<>(SCAN_BATCH_SIZE);
            try (Cursor<String> cursor = redisTemplate.scan(scanOptions)) {
                while (cursor.hasNext()) {
                    batch.add(cursor.next());
                    if (batch.size() >= SCAN_BATCH_SIZE) {
                        redisTemplate.delete(batch);
                        batch.clear();
                    }
                }
            }
            if (!batch.isEmpty()) {
                redisTemplate.delete(batch);
            }
            recordSuccess();
        } catch (Exception ex) {
            recordFailure("EVICT_PATTERN", pattern, ex);
        }
    }
}
