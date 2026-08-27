package com.demo.coupon.config;

import com.demo.coupon.lock.RedisDistributedLock;
import com.demo.coupon.service.CouponService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

@Component
public class ExpireScheduler {

    private final CouponService couponService;
    private final RedisDistributedLock distributedLock;

    public ExpireScheduler(CouponService couponService, RedisDistributedLock distributedLock) {
        this.couponService = couponService;
        this.distributedLock = distributedLock;
    }

    /** 每分钟把已过期未使用券标成 EXPIRED（多实例时仅一个节点执行） */
    @Scheduled(cron = "0 * * * * ?")
    public void expire() {
        String token = UUID.randomUUID().toString();
        if (!distributedLock.tryLock("scheduler:expire-coupon", token, Duration.ofMinutes(1))) {
            return;
        }
        try {
            couponService.markExpiredBatch();
        } finally {
            distributedLock.unlock("scheduler:expire-coupon", token);
        }
    }
}
