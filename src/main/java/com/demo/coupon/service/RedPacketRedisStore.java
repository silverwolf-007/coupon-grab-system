package com.demo.coupon.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

@Component
public class RedPacketRedisStore {
    public static final String POOL_KEY = "redpacket:pool:";
    public static final String IDEMPOTENT_KEY = "redpacket:idempotent:";
    public static final String ALGO_DOUBLE_AVG = "double_avg";
    public static final String ALGO_SKEWED = "skewed";

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> grabDoubleAvgScript;
    private final DefaultRedisScript<Long> grabSkewedScript;
    private final DefaultRedisScript<Long> rollbackScript;

    public RedPacketRedisStore(StringRedisTemplate redis,
                               DefaultRedisScript<Long> grabRedPacketScript,
                               DefaultRedisScript<Long> grabRedPacketSkewedScript,
                               DefaultRedisScript<Long> rollbackRedPacketScript) {
        this.redis = redis;
        this.grabDoubleAvgScript = grabRedPacketScript;
        this.grabSkewedScript = grabRedPacketSkewedScript;
        this.rollbackScript = rollbackRedPacketScript;
    }

    public void initPool(long redPacketId, long totalAmount, int totalCount, String algorithm) {
        String key = POOL_KEY + redPacketId;
        Map<String, String> pool = new HashMap<>();
        pool.put("amount", String.valueOf(totalAmount));
        pool.put("count", String.valueOf(totalCount));
        pool.put("total_count", String.valueOf(totalCount));
        pool.put("algo", normalizeAlgo(algorithm));
        redis.opsForHash().putAll(key, pool);
    }

    public Map<String, Long> getPool(long redPacketId) {
        String key = POOL_KEY + redPacketId;
        Object amountObj = redis.opsForHash().get(key, "amount");
        Object countObj = redis.opsForHash().get(key, "count");
        if (amountObj == null || countObj == null) {
            return null;
        }
        Map<String, Long> m = new HashMap<>();
        m.put("amount", Long.parseLong(amountObj.toString()));
        m.put("count", Long.parseLong(countObj.toString()));
        Object totalCountObj = redis.opsForHash().get(key, "total_count");
        if (totalCountObj != null) {
            m.put("total_count", Long.parseLong(totalCountObj.toString()));
        }
        return m;
    }

    public String getAlgorithm(long redPacketId) {
        Object algo = redis.opsForHash().get(POOL_KEY + redPacketId, "algo");
        return algo == null ? ALGO_SKEWED : algo.toString();
    }

    public boolean tryIdempotent(long redPacketId, long userId, Duration ttl) {
        Boolean ok = redis.opsForValue().setIfAbsent(
                IDEMPOTENT_KEY + redPacketId + ":" + userId,
                "1",
                ttl);
        return Boolean.TRUE.equals(ok);
    }

    public void clearIdempotent(long redPacketId, long userId) {
        redis.delete(IDEMPOTENT_KEY + redPacketId + ":" + userId);
    }

    public long grabAtomic(long redPacketId) {
        String key = POOL_KEY + redPacketId;
        String algo = getAlgorithm(redPacketId);
        DefaultRedisScript<Long> script = ALGO_DOUBLE_AVG.equalsIgnoreCase(algo)
                ? grabDoubleAvgScript
                : grabSkewedScript;
        Long r = redis.execute(script, Collections.singletonList(key));
        return r == null ? -2 : r;
    }

    public void rollbackGrab(long redPacketId, long amount) {
        redis.execute(rollbackScript, Collections.singletonList(POOL_KEY + redPacketId), String.valueOf(amount));
    }

    public void deletePool(long redPacketId) {
        redis.delete(POOL_KEY + redPacketId);
    }

    private String normalizeAlgo(String algorithm) {
        if (ALGO_DOUBLE_AVG.equalsIgnoreCase(algorithm)) {
            return ALGO_DOUBLE_AVG;
        }
        return ALGO_SKEWED;
    }
}
