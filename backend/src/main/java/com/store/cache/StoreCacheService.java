package com.store.cache;

import com.fasterxml.jackson.core.type.TypeReference;

public interface StoreCacheService {

    boolean isEnabled();

    <T> T get(String key, Class<T> type);

    <T> T get(String key, TypeReference<T> typeRef);

    void put(String key, Object value, long ttlSeconds);

    void evict(String key);

    void evictByPattern(String pattern);
}
