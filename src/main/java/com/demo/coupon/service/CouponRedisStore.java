package com.demo.coupon.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;

@Component
public class CouponRedisStore {
    public static final String STOCK_KEY = "coupon:stock:";
    public static final String IDEMPOTENT_KEY = "coupon:idempotent:";

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> decrStockScript;

    public CouponRedisStore(StringRedisTemplate redis, DefaultRedisScript<Long> decrStockScript) {
        this.redis = redis;
        this.decrStockScript = decrStockScript;
    }

    public void initStock(long activityId, int totalStock) {
        redis.opsForValue().set(STOCK_KEY + activityId, String.valueOf(totalStock));
    }

    public Long getStock(long activityId) {
        String v = redis.opsForValue().get(STOCK_KEY + activityId);
        return v == null ? null : Long.parseLong(v);
    }

    /** @return true 表示首次占坑成功 */
    public boolean tryIdempotent(long activityId, long userId, Duration ttl) {
        Boolean ok = redis.opsForValue().setIfAbsent(
                IDEMPOTENT_KEY + activityId + ":" + userId,
                "1",
                ttl);
        return Boolean.TRUE.equals(ok);
    }

    public void clearIdempotent(long activityId, long userId) {
        redis.delete(IDEMPOTENT_KEY + activityId + ":" + userId);
    }

    /**
     * Lua 原子扣减。
     * @return 扣减后剩余库存；-1 已抢完；-2 key 不存在
     */
    public long decrStockAtomic(long activityId) {
        Long r = redis.execute(decrStockScript, Collections.singletonList(STOCK_KEY + activityId));
        return r == null ? -2 : r;
    }

    public void incrStock(long activityId) {
        redis.opsForValue().increment(STOCK_KEY + activityId);
    }

    public void deleteStock(long activityId) {
        redis.delete(STOCK_KEY + activityId);
    }
}
