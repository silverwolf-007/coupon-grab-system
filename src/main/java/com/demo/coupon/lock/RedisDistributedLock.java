package com.demo.coupon.lock;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.UUID;
import java.util.function.Supplier;

@Component
public class RedisDistributedLock {

    private static final String LOCK_PREFIX = "lock:";

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> acquireScript;
    private final DefaultRedisScript<Long> releaseScript;

    public RedisDistributedLock(StringRedisTemplate redis,
                                DefaultRedisScript<Long> lockAcquireScript,
                                DefaultRedisScript<Long> lockReleaseScript) {
        this.redis = redis;
        this.acquireScript = lockAcquireScript;
        this.releaseScript = lockReleaseScript;
    }

    public boolean tryLock(String key, String token, Duration ttl) {
        Long ok = redis.execute(acquireScript,
                Collections.singletonList(LOCK_PREFIX + key),
                token,
                String.valueOf(ttl.toMillis()));
        return ok != null && ok == 1L;
    }

    public void unlock(String key, String token) {
        redis.execute(releaseScript, Collections.singletonList(LOCK_PREFIX + key), token);
    }

    public <T> T executeWithLock(String key, Duration ttl, Supplier<T> action) {
        String token = UUID.randomUUID().toString();
        if (!tryLock(key, token, ttl)) {
            throw new LockBusyException("资源繁忙，请稍后重试: " + key);
        }
        try {
            return action.get();
        } finally {
            unlock(key, token);
        }
    }

    public void runWithLock(String key, Duration ttl, Runnable action) {
        executeWithLock(key, ttl, () -> {
            action.run();
            return null;
        });
    }
}
