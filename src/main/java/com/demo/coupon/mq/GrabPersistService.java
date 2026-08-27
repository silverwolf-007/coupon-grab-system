package com.demo.coupon.mq;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.demo.coupon.entity.UserCoupon;
import com.demo.coupon.entity.UserRedPacket;
import com.demo.coupon.mapper.ActivityMapper;
import com.demo.coupon.mapper.RedPacketMapper;
import com.demo.coupon.mapper.UserCouponMapper;
import com.demo.coupon.mapper.UserRedPacketMapper;
import com.demo.coupon.service.CouponRedisStore;
import com.demo.coupon.service.RedPacketRedisStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class GrabPersistService {

    private static final Logger log = LoggerFactory.getLogger(GrabPersistService.class);

    private final UserCouponMapper userCouponMapper;
    private final UserRedPacketMapper userRedPacketMapper;
    private final ActivityMapper activityMapper;
    private final RedPacketMapper redPacketMapper;
    private final CouponRedisStore couponRedisStore;
    private final RedPacketRedisStore redPacketRedisStore;

    public GrabPersistService(UserCouponMapper userCouponMapper,
                              UserRedPacketMapper userRedPacketMapper,
                              ActivityMapper activityMapper,
                              RedPacketMapper redPacketMapper,
                              CouponRedisStore couponRedisStore,
                              RedPacketRedisStore redPacketRedisStore) {
        this.userCouponMapper = userCouponMapper;
        this.userRedPacketMapper = userRedPacketMapper;
        this.activityMapper = activityMapper;
        this.redPacketMapper = redPacketMapper;
        this.couponRedisStore = couponRedisStore;
        this.redPacketRedisStore = redPacketRedisStore;
    }

    @Transactional
    public void persistCoupon(GrabCouponMessage msg) {
        UserCoupon existed = userCouponMapper.selectOne(
                new LambdaQueryWrapper<UserCoupon>()
                        .eq(UserCoupon::getActivityId, msg.getActivityId())
                        .eq(UserCoupon::getUserId, msg.getUserId()));
        if (existed != null) {
            return;
        }
        try {
            UserCoupon coupon = new UserCoupon();
            coupon.setActivityId(msg.getActivityId());
            coupon.setUserId(msg.getUserId());
            coupon.setAmount(msg.getAmount());
            coupon.setStatus("UNUSED");
            coupon.setGrabbedAt(msg.getGrabbedAt());
            coupon.setExpireAt(msg.getExpireAt());
            coupon.setCreatedAt(LocalDateTime.now());
            userCouponMapper.insert(coupon);
            activityMapper.decrRemainStock(msg.getActivityId());
        } catch (DataIntegrityViolationException dup) {
            log.warn("coupon duplicate persist activityId={} userId={}", msg.getActivityId(), msg.getUserId());
            couponRedisStore.incrStock(msg.getActivityId());
            couponRedisStore.clearIdempotent(msg.getActivityId(), msg.getUserId());
        }
    }

    @Transactional
    public void persistRedPacket(GrabRedPacketMessage msg) {
        UserRedPacket existed = userRedPacketMapper.selectOne(
                new LambdaQueryWrapper<UserRedPacket>()
                        .eq(UserRedPacket::getRedPacketId, msg.getRedPacketId())
                        .eq(UserRedPacket::getUserId, msg.getUserId()));
        if (existed != null) {
            return;
        }
        try {
            UserRedPacket record = new UserRedPacket();
            record.setRedPacketId(msg.getRedPacketId());
            record.setUserId(msg.getUserId());
            record.setAmount(msg.getAmount());
            record.setGrabbedAt(msg.getGrabbedAt());
            record.setCreatedAt(LocalDateTime.now());
            userRedPacketMapper.insert(record);
            redPacketMapper.claim(msg.getRedPacketId(), msg.getAmount());
        } catch (DataIntegrityViolationException dup) {
            log.warn("red packet duplicate persist id={} userId={}", msg.getRedPacketId(), msg.getUserId());
            redPacketRedisStore.rollbackGrab(msg.getRedPacketId(), msg.getAmount());
            redPacketRedisStore.clearIdempotent(msg.getRedPacketId(), msg.getUserId());
        }
    }

    public void compensateCoupon(GrabCouponMessage msg) {
        log.error("coupon persist failed after retries, rollback redis activityId={} userId={}",
                msg.getActivityId(), msg.getUserId());
        couponRedisStore.incrStock(msg.getActivityId());
        couponRedisStore.clearIdempotent(msg.getActivityId(), msg.getUserId());
    }

    public void compensateRedPacket(GrabRedPacketMessage msg) {
        log.error("red packet persist failed after retries, rollback redis id={} userId={}",
                msg.getRedPacketId(), msg.getUserId());
        redPacketRedisStore.rollbackGrab(msg.getRedPacketId(), msg.getAmount());
        redPacketRedisStore.clearIdempotent(msg.getRedPacketId(), msg.getUserId());
    }
}
