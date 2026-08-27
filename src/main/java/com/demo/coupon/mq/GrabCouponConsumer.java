package com.demo.coupon.mq;

import com.demo.coupon.config.RabbitMqConfig;
import com.demo.coupon.lock.RedisDistributedLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@ConditionalOnProperty(name = "app.mq.enabled", havingValue = "true", matchIfMissing = true)
public class GrabCouponConsumer {

    private static final Logger log = LoggerFactory.getLogger(GrabCouponConsumer.class);

    private final GrabPersistService persistService;
    private final RedisDistributedLock distributedLock;

    public GrabCouponConsumer(GrabPersistService persistService, RedisDistributedLock distributedLock) {
        this.persistService = persistService;
        this.distributedLock = distributedLock;
    }

    @RabbitListener(queues = RabbitMqConfig.COUPON_QUEUE)
    public void onMessage(GrabCouponMessage message) {
        String lockKey = "persist:coupon:" + message.getActivityId() + ":" + message.getUserId();
        distributedLock.runWithLock(lockKey, Duration.ofSeconds(10), () -> persistService.persistCoupon(message));
        log.info("coupon persisted async activityId={} userId={}", message.getActivityId(), message.getUserId());
    }

    @RabbitListener(queues = RabbitMqConfig.COUPON_DLQ)
    public void onDeadLetter(GrabCouponMessage message) {
        persistService.compensateCoupon(message);
    }
}
