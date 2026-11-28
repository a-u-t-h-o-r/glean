package com.glean.common.ratelimit;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

/**
 * Caffeine 固定窗口限流（backend-guide §10）：登录 5 次/分钟/IP、建页 10 次/分钟/用户、其他 120 次/分钟/用户。
 * 这里只提供计数原语，具体配额由调用点决定。
 */
@Component
public class RateLimiter {

    private record Window(long startMillis, int count) {
    }

    private final Cache<String, Window> cache = Caffeine.newBuilder()
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .maximumSize(100_000)
            .build();

    /**
     * @return true=放行；false=超限。超限时 {@link #retryAfterSeconds(String)} 给出建议等待秒数。
     */
    public boolean tryAcquire(String key, int limit, Duration window) {
        long now = System.currentTimeMillis();
        long windowMillis = window.toMillis();
        Window current = cache.get(key, k -> new Window(now, 0));
        synchronized (current) {
            if (now - current.startMillis() >= windowMillis) {
                cache.put(key, new Window(now, 1));
                return true;
            }
            if (current.count() >= limit) {
                return false;
            }
            cache.put(key, new Window(current.startMillis(), current.count() + 1));
            return true;
        }
    }

    public int retryAfterSeconds(String key, Duration window) {
        Window current = cache.getIfPresent(key);
        if (current == null) {
            return (int) window.toSeconds();
        }
        long elapsed = System.currentTimeMillis() - current.startMillis();
        long remain = window.toMillis() - elapsed;
        return (int) Math.max(1, (remain + 999) / 1000);
    }

    public void reset(String key) {
        cache.invalidate(key);
    }
}
