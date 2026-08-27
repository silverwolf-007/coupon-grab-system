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
public class GrabRedPacketConsumer {

    private static final Logger log = LoggerFactory.getLogger(GrabRedPacketConsumer.class);

    private final GrabPersistService persistService;
    private final RedisDistributedLock distributedLock;

    public GrabRedPacketConsumer(GrabPersistService persistService, RedisDistributedLock distributedLock) {
        this.persistService = persistService;
        this.distributedLock = distributedLock;
    }

    @RabbitListener(queues = RabbitMqConfig.RED_PACKET_QUEUE)
    public void onMessage(GrabRedPacketMessage message) {
        String lockKey = "persist:redpacket:" + message.getRedPacketId() + ":" + message.getUserId();
        distributedLock.runWithLock(lockKey, Duration.ofSeconds(10), () -> persistService.persistRedPacket(message));
        log.info("red packet persisted async id={} userId={} amount={}",
                message.getRedPacketId(), message.getUserId(), message.getAmount());
    }

    @RabbitListener(queues = RabbitMqConfig.RED_PACKET_DLQ)
    public void onDeadLetter(GrabRedPacketMessage message) {
        persistService.compensateRedPacket(message);
    }
}
