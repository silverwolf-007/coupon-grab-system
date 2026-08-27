package com.demo.coupon.mq;

import java.time.LocalDateTime;

public class GrabRedPacketMessage {
    private long redPacketId;
    private long userId;
    private long amount;
    private LocalDateTime grabbedAt;

    public GrabRedPacketMessage() {
    }

    public GrabRedPacketMessage(long redPacketId, long userId, long amount, LocalDateTime grabbedAt) {
        this.redPacketId = redPacketId;
        this.userId = userId;
        this.amount = amount;
        this.grabbedAt = grabbedAt;
    }

    public long getRedPacketId() {
        return redPacketId;
    }

    public void setRedPacketId(long redPacketId) {
        this.redPacketId = redPacketId;
    }

    public long getUserId() {
        return userId;
    }

    public void setUserId(long userId) {
        this.userId = userId;
    }

    public long getAmount() {
        return amount;
    }

    public void setAmount(long amount) {
        this.amount = amount;
    }

    public LocalDateTime getGrabbedAt() {
        return grabbedAt;
    }

    public void setGrabbedAt(LocalDateTime grabbedAt) {
        this.grabbedAt = grabbedAt;
    }
}
