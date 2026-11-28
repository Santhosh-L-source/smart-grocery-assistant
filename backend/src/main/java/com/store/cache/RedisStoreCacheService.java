package com.store.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Set;

@Service
public class RedisStoreCacheService implements StoreCacheService {

    private static final Logger log = LoggerFactory.getLogger(RedisStoreCacheService.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final boolean redisEnabled;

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

    @Override
    public <T> T get(String key, Class<T> type) {
        if (!isEnabled() || key == null) {
            return null;
        }
        try {
            String raw = redisTemplate.opsForValue().get(key);
            if (raw == null) {
                return null;
            }
            return objectMapper.readValue(raw, type);
        } catch (Exception ex) {
            log.warn("Redis cache GET failed for key '{}', falling back to PostgreSQL: {}", key, ex.getMessage());
            return null;
        }
    }

    @Override
    public <T> T get(String key, TypeReference<T> typeRef) {
        if (!isEnabled() || key == null) {
            return null;
        }
        try {
            String raw = redisTemplate.opsForValue().get(key);
            if (raw == null) {
                return null;
            }
            return objectMapper.readValue(raw, typeRef);
        } catch (Exception ex) {
            log.warn("Redis cache GET failed for key '{}', falling back to PostgreSQL: {}", key, ex.getMessage());
            return null;
        }
    }

    @Override
    public void put(String key, Object value, long ttlSeconds) {
        if (!isEnabled() || key == null || value == null || ttlSeconds <= 0) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, json, Duration.ofSeconds(ttlSeconds));
        } catch (Exception ex) {
            log.warn("Redis cache PUT failed for key '{}': {}", key, ex.getMessage());
        }
    }

    @Override
    public void evict(String key) {
        if (!isEnabled() || key == null) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (Exception ex) {
            log.warn("Redis cache EVICT failed for key '{}': {}", key, ex.getMessage());
        }
    }

    @Override
    public void evictByPattern(String pattern) {
        if (!isEnabled() || pattern == null) {
            return;
        }
        try {
            Set<String> keys = redisTemplate.keys(pattern);
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        } catch (Exception ex) {
            log.warn("Redis cache EVICT pattern failed for '{}': {}", pattern, ex.getMessage());
        }
    }
}
