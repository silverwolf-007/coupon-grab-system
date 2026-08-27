package com.demo.coupon.dto;

import com.demo.coupon.entity.UserCoupon;
import com.demo.coupon.entity.UserRedPacket;

import java.time.LocalDateTime;

public class GrabResult {
    private Long id;
    private Long activityId;
    private Long redPacketId;
    private Long userId;
    private Long amount;
    private String status;
    private LocalDateTime grabbedAt;
    private LocalDateTime expireAt;
    /** SYNC | ASYNC_MQ */
    private String persistMode;
    private String hint;

    public static GrabResult fromCoupon(UserCoupon coupon, String persistMode) {
        GrabResult r = new GrabResult();
        r.id = coupon.getId();
        r.activityId = coupon.getActivityId();
        r.userId = coupon.getUserId();
        r.amount = coupon.getAmount() == null ? null : coupon.getAmount().longValue();
        r.status = coupon.getStatus();
        r.grabbedAt = coupon.getGrabbedAt();
        r.expireAt = coupon.getExpireAt();
        r.persistMode = persistMode;
        if ("ASYNC_MQ".equals(persistMode)) {
            r.hint = "Redis 已扣库存，MySQL 记录异步写入中";
        }
        return r;
    }

    public static GrabResult fromRedPacket(UserRedPacket record, String persistMode) {
        GrabResult r = new GrabResult();
        r.id = record.getId();
        r.redPacketId = record.getRedPacketId();
        r.userId = record.getUserId();
        r.amount = record.getAmount();
        r.grabbedAt = record.getGrabbedAt();
        r.persistMode = persistMode;
        if ("ASYNC_MQ".equals(persistMode)) {
            r.hint = "Redis 已拆金额，MySQL 记录异步写入中";
        }
        return r;
    }

    public Long getId() {
        return id;
    }

    public Long getActivityId() {
        return activityId;
    }

    public Long getRedPacketId() {
        return redPacketId;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getAmount() {
        return amount;
    }

    public String getStatus() {
        return status;
    }

    public LocalDateTime getGrabbedAt() {
        return grabbedAt;
    }

    public LocalDateTime getExpireAt() {
        return expireAt;
    }

    public String getPersistMode() {
        return persistMode;
    }

    public String getHint() {
        return hint;
    }
}
