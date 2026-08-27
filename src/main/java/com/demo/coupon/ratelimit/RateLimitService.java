package com.demo.coupon.ratelimit;

import com.demo.coupon.config.AppProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.UUID;

@Component
public class RateLimitService {

    private static final String USER_PREFIX = "ratelimit:grab:user:";
    private static final String IP_PREFIX = "ratelimit:grab:ip:";

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> rateLimitScript;
    private final AppProperties appProperties;

    public RateLimitService(StringRedisTemplate redis,
                            DefaultRedisScript<Long> rateLimitScript,
                            AppProperties appProperties) {
        this.redis = redis;
        this.rateLimitScript = rateLimitScript;
        this.appProperties = appProperties;
    }

    public boolean allowGrab(long userId, String clientIp) {
        if (!appProperties.getRateLimit().isEnabled()) {
            return true;
        }
        AppProperties.Grab cfg = appProperties.getRateLimit().getGrab();
        long now = System.currentTimeMillis();
        String suffix = UUID.randomUUID().toString();
        if (!allow(USER_PREFIX + userId, cfg.getWindowMs(), cfg.getMaxPerUser(), now, suffix)) {
            return false;
        }
        if (clientIp != null && !clientIp.isBlank()) {
            return allow(IP_PREFIX + clientIp, cfg.getWindowMs(), cfg.getMaxPerIp(), now, suffix + ":ip");
        }
        return true;
    }

    private boolean allow(String key, long windowMs, int max, long now, String member) {
        Long ok = redis.execute(rateLimitScript,
                Collections.singletonList(key),
                String.valueOf(windowMs),
                String.valueOf(max),
                String.valueOf(now),
                member);
        return ok != null && ok == 1L;
    }
}
