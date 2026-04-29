package com.example.demo.config;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * NFR1 – Caching layer.
 * Uses ConcurrentMapCacheManager (in-memory) for dev/demo.
 * In production, swap the bean for a RedisCacheManager backed by
 * spring-boot-starter-data-redis + Lettuce.
 *
 * Caches defined:
 *   "userProfiles"  – User entity lookups by email
 *   "walletBalance" – Wallet balance snapshots
 *   "analytics"     – Monthly analytics results (heavy aggregation)
 */
@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    public CacheManager cacheManager() {
        return new ConcurrentMapCacheManager(
                "userProfiles",
                "walletBalance",
                "analytics"
        );
    }
}
