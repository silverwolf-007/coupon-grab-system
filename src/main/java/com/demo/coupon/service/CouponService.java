package com.demo.coupon.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.coupon.common.BizException;
import com.demo.coupon.common.ErrorCodes;
import com.demo.coupon.config.AppProperties;
import com.demo.coupon.dto.CreateActivityRequest;
import com.demo.coupon.dto.GrabResult;
import com.demo.coupon.entity.Activity;
import com.demo.coupon.entity.UserCoupon;
import com.demo.coupon.lock.RedisDistributedLock;
import com.demo.coupon.mapper.ActivityMapper;
import com.demo.coupon.mapper.UserCouponMapper;
import com.demo.coupon.mq.GrabCouponMessage;
import com.demo.coupon.mq.GrabEventPublisher;
import com.demo.coupon.mq.GrabPersistService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class CouponService {

    private final ActivityMapper activityMapper;
    private final UserCouponMapper userCouponMapper;
    private final CouponRedisStore redisStore;
    private final RedisDistributedLock distributedLock;
    private final GrabPersistService grabPersistService;
    private final AppProperties appProperties;
    private final ObjectProvider<GrabEventPublisher> grabEventPublisher;

    public CouponService(ActivityMapper activityMapper,
                         UserCouponMapper userCouponMapper,
                         CouponRedisStore redisStore,
                         RedisDistributedLock distributedLock,
                         GrabPersistService grabPersistService,
                         AppProperties appProperties,
                         ObjectProvider<GrabEventPublisher> grabEventPublisher) {
        this.activityMapper = activityMapper;
        this.userCouponMapper = userCouponMapper;
        this.redisStore = redisStore;
        this.distributedLock = distributedLock;
        this.grabPersistService = grabPersistService;
        this.appProperties = appProperties;
        this.grabEventPublisher = grabEventPublisher;
    }

    public Activity createActivity(CreateActivityRequest req) {
        String lockKey = "create:activity:" + (req.getId() != null ? req.getId() : req.getName());
        return distributedLock.executeWithLock(lockKey, Duration.ofSeconds(5), () -> doCreateActivity(req));
    }

    @Transactional
    protected Activity doCreateActivity(CreateActivityRequest req) {
        if (!req.getEndTime().isAfter(req.getStartTime())) {
            throw new BizException(ErrorCodes.BAD_REQUEST, "结束时间必须晚于开始时间");
        }
        int limit = req.getLimitPerUser() == null ? 1 : req.getLimitPerUser();
        if (limit != 1) {
            throw new BizException(ErrorCodes.BAD_REQUEST, "当前仅支持每人限领 1 次");
        }
        Activity a = new Activity();
        a.setName(req.getName());
        a.setTotalStock(req.getTotalStock());
        a.setRemainStock(req.getTotalStock());
        a.setAmount(req.getAmount());
        a.setLimitPerUser(limit);
        a.setStartTime(req.getStartTime());
        a.setEndTime(req.getEndTime());
        a.setExpireAt(req.getExpireAt());
        a.setStatus("ONLINE");
        a.setCreatedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        Long assignedId = resolveNewActivityId(req.getId(), req.getIdMode());
        if (assignedId != null) {
            a.setId(assignedId);
        }
        activityMapper.insert(a);
        redisStore.initStock(a.getId(), a.getTotalStock());
        return a;
    }

    public List<Activity> listAllActivities() {
        return activityMapper.selectList(
                new LambdaQueryWrapper<Activity>().orderByDesc(Activity::getId));
    }

    @Transactional
    public void deleteActivity(long id) {
        Activity a = activityMapper.selectById(id);
        if (a == null) {
            throw new BizException(ErrorCodes.ACTIVITY_MISSING, "活动不存在");
        }
        userCouponMapper.delete(
                new LambdaQueryWrapper<UserCoupon>().eq(UserCoupon::getActivityId, id));
        activityMapper.deleteById(id);
        redisStore.deleteStock(id);
    }

    public UserCoupon findUserCoupon(long activityId, long userId) {
        return findCoupon(activityId, userId);
    }

    private Long resolveNewActivityId(Long requestedId, String idMode) {
        if (requestedId != null) {
            if (activityMapper.selectById(requestedId) != null) {
                throw new BizException(ErrorCodes.BAD_REQUEST, "活动 ID 已存在: " + requestedId);
            }
            return requestedId;
        }
        if ("random".equalsIgnoreCase(idMode)) {
            for (int i = 0; i < 20; i++) {
                long candidate = ThreadLocalRandom.current().nextLong(100_000L, 9_999_999_999L);
                if (activityMapper.selectById(candidate) == null) {
                    return candidate;
                }
            }
            throw new BizException(ErrorCodes.SERVER, "随机 ID 生成失败，请重试");
        }
        return null;
    }

    public Map<String, Object> getActivity(long id) {
        Activity a = activityMapper.selectById(id);
        if (a == null) {
            throw new BizException(ErrorCodes.ACTIVITY_MISSING, "活动不存在");
        }
        Long redisStock = redisStore.getStock(id);
        Map<String, Object> m = new HashMap<>();
        m.put("activity", a);
        m.put("redisRemainStock", redisStock);
        m.put("phase", resolvePhase(a, redisStock));
        return m;
    }

    /**
     * 抢券：幂等 → Lua 扣库存 → MQ 异步入库（或同步落库）→ 失败回滚 Redis。
     */
    public GrabResult grab(long activityId, long userId) {
        Activity a = activityMapper.selectById(activityId);
        if (a == null) {
            throw new BizException(ErrorCodes.ACTIVITY_MISSING, "活动不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(a.getStartTime())) {
            throw new BizException(ErrorCodes.NOT_STARTED, "活动未开始");
        }
        if (now.isAfter(a.getEndTime())) {
            throw new BizException(ErrorCodes.ENDED, "活动已结束");
        }

        UserCoupon existed = findCoupon(activityId, userId);
        if (existed != null) {
            throw new BizException(ErrorCodes.ALREADY_GRABBED, "已领取过该活动券");
        }

        Duration ttl = Duration.between(now, a.getEndTime().plusDays(1));
        if (ttl.isNegative() || ttl.isZero()) {
            ttl = Duration.ofDays(1);
        }
        boolean first = redisStore.tryIdempotent(activityId, userId, ttl);
        if (!first) {
            throw new BizException(ErrorCodes.ALREADY_GRABBED, "已领取过该活动券");
        }

        long left = redisStore.decrStockAtomic(activityId);
        if (left == -2) {
            redisStore.clearIdempotent(activityId, userId);
            throw new BizException(ErrorCodes.ACTIVITY_MISSING, "活动库存未初始化");
        }
        if (left < 0) {
            redisStore.clearIdempotent(activityId, userId);
            throw new BizException(ErrorCodes.SOLD_OUT, "已抢完");
        }

        UserCoupon coupon = buildCoupon(activityId, userId, a.getAmount(), now, a.getExpireAt());
        GrabCouponMessage message = new GrabCouponMessage(
                activityId, userId, a.getAmount(), now, a.getExpireAt());

        if (appProperties.getMq().isEnabled()) {
            try {
                GrabEventPublisher publisher = grabEventPublisher.getIfAvailable();
                if (publisher == null) {
                    throw new BizException(ErrorCodes.SERVER, "MQ 未就绪，请检查 RabbitMQ");
                }
                publisher.publishCoupon(message);
                return GrabResult.fromCoupon(coupon, "ASYNC_MQ");
            } catch (RuntimeException ex) {
                redisStore.incrStock(activityId);
                redisStore.clearIdempotent(activityId, userId);
                throw ex;
            }
        }

        try {
            grabPersistService.persistCoupon(message);
            UserCoupon saved = findCoupon(activityId, userId);
            return GrabResult.fromCoupon(saved != null ? saved : coupon, "SYNC");
        } catch (DataIntegrityViolationException dup) {
            redisStore.incrStock(activityId);
            redisStore.clearIdempotent(activityId, userId);
            throw new BizException(ErrorCodes.ALREADY_GRABBED, "已领取过该活动券");
        } catch (RuntimeException ex) {
            redisStore.incrStock(activityId);
            redisStore.clearIdempotent(activityId, userId);
            throw ex;
        }
    }

    public List<UserCoupon> listByActivity(long activityId) {
        List<UserCoupon> list = userCouponMapper.selectList(
                new LambdaQueryWrapper<UserCoupon>()
                        .eq(UserCoupon::getActivityId, activityId)
                        .orderByDesc(UserCoupon::getGrabbedAt));
        LocalDateTime now = LocalDateTime.now();
        for (UserCoupon c : list) {
            if ("UNUSED".equals(c.getStatus()) && c.getExpireAt() != null && now.isAfter(c.getExpireAt())) {
                c.setStatus("EXPIRED");
            }
        }
        return list;
    }

    public List<UserCoupon> listCoupons(long userId) {
        List<UserCoupon> list = userCouponMapper.selectList(
                new LambdaQueryWrapper<UserCoupon>()
                        .eq(UserCoupon::getUserId, userId)
                        .orderByDesc(UserCoupon::getGrabbedAt));
        LocalDateTime now = LocalDateTime.now();
        for (UserCoupon c : list) {
            if ("UNUSED".equals(c.getStatus()) && c.getExpireAt() != null && now.isAfter(c.getExpireAt())) {
                c.setStatus("EXPIRED");
            }
        }
        return list;
    }

    public void markExpiredBatch() {
        LocalDateTime now = LocalDateTime.now();
        List<UserCoupon> list = userCouponMapper.selectList(
                new LambdaQueryWrapper<UserCoupon>()
                        .eq(UserCoupon::getStatus, "UNUSED")
                        .lt(UserCoupon::getExpireAt, now));
        for (UserCoupon c : list) {
            c.setStatus("EXPIRED");
            userCouponMapper.updateById(c);
        }
    }

    private UserCoupon buildCoupon(long activityId, long userId, int amount,
                                   LocalDateTime grabbedAt, LocalDateTime expireAt) {
        UserCoupon coupon = new UserCoupon();
        coupon.setActivityId(activityId);
        coupon.setUserId(userId);
        coupon.setAmount(amount);
        coupon.setStatus("UNUSED");
        coupon.setGrabbedAt(grabbedAt);
        coupon.setExpireAt(expireAt);
        return coupon;
    }

    private UserCoupon findCoupon(long activityId, long userId) {
        return userCouponMapper.selectOne(
                new LambdaQueryWrapper<UserCoupon>()
                        .eq(UserCoupon::getActivityId, activityId)
                        .eq(UserCoupon::getUserId, userId));
    }

    private String resolvePhase(Activity a, Long redisStock) {
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(a.getStartTime())) {
            return "NOT_STARTED";
        }
        if (now.isAfter(a.getEndTime())) {
            return "ENDED";
        }
        if (redisStock != null && redisStock <= 0) {
            return "SOLD_OUT";
        }
        return "RUNNING";
    }
}
