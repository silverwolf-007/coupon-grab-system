package com.demo.coupon.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.coupon.config.AppProperties;
import com.demo.coupon.dto.CreateActivityRequest;
import com.demo.coupon.entity.Activity;
import com.demo.coupon.entity.UserCoupon;
import com.demo.coupon.mapper.UserCouponMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 进程内并发自检：多线程同时抢券，验证领取数不超过库存。
 */
@Service
public class ConcurrencyProbeService {

    private final CouponService couponService;
    private final UserCouponMapper userCouponMapper;
    private final AppProperties appProperties;

    public ConcurrencyProbeService(CouponService couponService,
                                     UserCouponMapper userCouponMapper,
                                     AppProperties appProperties) {
        this.couponService = couponService;
        this.userCouponMapper = userCouponMapper;
        this.appProperties = appProperties;
    }

    public Map<String, Object> runProbe(int stock, int threads) throws InterruptedException {
        if (stock < 1 || threads < 1) {
            throw new IllegalArgumentException("stock/threads 必须 > 0");
        }
        if (threads > 2000) {
            throw new IllegalArgumentException("本机自检线程数建议 ≤ 2000");
        }

        LocalDateTime now = LocalDateTime.now();
        CreateActivityRequest req = new CreateActivityRequest();
        req.setName("probe-" + System.currentTimeMillis());
        req.setTotalStock(stock);
        req.setAmount(1);
        req.setLimitPerUser(1);
        req.setStartTime(now.minusMinutes(1));
        req.setEndTime(now.plusHours(2));
        req.setExpireAt(now.plusDays(7));
        Activity activity = couponService.createActivity(req);
        long activityId = activity.getId();

        AtomicInteger success = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();
        AtomicInteger already = new AtomicInteger();
        AtomicInteger otherFail = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(Math.min(threads, 200));
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        for (int i = 0; i < threads; i++) {
            final long userId = 10_000_000L + i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    couponService.grab(activityId, userId);
                    success.incrementAndGet();
                } catch (com.demo.coupon.common.BizException be) {
                    if (be.getCode() == com.demo.coupon.common.ErrorCodes.SOLD_OUT) {
                        soldOut.incrementAndGet();
                    } else if (be.getCode() == com.demo.coupon.common.ErrorCodes.ALREADY_GRABBED) {
                        already.incrementAndGet();
                    } else {
                        otherFail.incrementAndGet();
                    }
                } catch (Exception e) {
                    otherFail.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        ready.await(30, TimeUnit.SECONDS);
        long t0 = System.nanoTime();
        start.countDown();
        boolean finished = done.await(120, TimeUnit.SECONDS);
        long costMs = (System.nanoTime() - t0) / 1_000_000L;
        pool.shutdownNow();

        if (appProperties.getMq().isEnabled()) {
            waitForAsyncPersist(activityId, Math.min(success.get(), stock), 30_000L);
        }

        Long dbCount = userCouponMapper.selectCount(
                new LambdaQueryWrapper<UserCoupon>().eq(UserCoupon::getActivityId, activityId));
        boolean noOversell = dbCount != null && dbCount <= stock;
        boolean exactWhenEnoughUsers = threads >= stock && dbCount != null && dbCount == (long) stock;

        Map<String, Object> result = new HashMap<>();
        result.put("activityId", activityId);
        result.put("stock", stock);
        result.put("threads", threads);
        result.put("success", success.get());
        result.put("soldOut", soldOut.get());
        result.put("alreadyGrabbed", already.get());
        result.put("otherFail", otherFail.get());
        result.put("dbCouponCount", dbCount);
        result.put("costMs", costMs);
        result.put("finishedInTime", finished);
        result.put("noOversell", noOversell);
        result.put("exactMatchStock", exactWhenEnoughUsers);
        result.put("verdict", noOversell
                ? (exactWhenEnoughUsers ? "PASS: 无超发，且成功数=库存" : "PASS: 无超发")
                : "FAIL: 超发");
        return result;
    }

    private void waitForAsyncPersist(long activityId, int expectedMin, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            Long count = userCouponMapper.selectCount(
                    new LambdaQueryWrapper<UserCoupon>().eq(UserCoupon::getActivityId, activityId));
            if (count != null && count >= expectedMin) {
                return;
            }
            Thread.sleep(200L);
        }
    }
}
