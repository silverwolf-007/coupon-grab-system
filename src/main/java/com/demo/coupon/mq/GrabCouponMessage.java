package com.demo.coupon.mq;

import java.time.LocalDateTime;

public class GrabCouponMessage {
    private long activityId;
    private long userId;
    private int amount;
    private LocalDateTime grabbedAt;
    private LocalDateTime expireAt;

    public GrabCouponMessage() {
    }

    public GrabCouponMessage(long activityId, long userId, int amount,
                             LocalDateTime grabbedAt, LocalDateTime expireAt) {
        this.activityId = activityId;
        this.userId = userId;
        this.amount = amount;
        this.grabbedAt = grabbedAt;
        this.expireAt = expireAt;
    }

    public long getActivityId() {
        return activityId;
    }

    public void setActivityId(long activityId) {
        this.activityId = activityId;
    }

    public long getUserId() {
        return userId;
    }

    public void setUserId(long userId) {
        this.userId = userId;
    }

    public int getAmount() {
        return amount;
    }

    public void setAmount(int amount) {
        this.amount = amount;
    }

    public LocalDateTime getGrabbedAt() {
        return grabbedAt;
    }

    public void setGrabbedAt(LocalDateTime grabbedAt) {
        this.grabbedAt = grabbedAt;
    }

    public LocalDateTime getExpireAt() {
        return expireAt;
    }

    public void setExpireAt(LocalDateTime expireAt) {
        this.expireAt = expireAt;
    }
}
