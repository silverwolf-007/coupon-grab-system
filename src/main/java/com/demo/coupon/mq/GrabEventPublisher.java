package com.demo.coupon.mq;

import com.demo.coupon.config.AppProperties;
import com.demo.coupon.config.RabbitMqConfig;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.mq.enabled", havingValue = "true", matchIfMissing = true)
public class GrabEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    public GrabEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publishCoupon(GrabCouponMessage message) {
        rabbitTemplate.convertAndSend(
                RabbitMqConfig.EXCHANGE,
                RabbitMqConfig.COUPON_ROUTING,
                message);
    }

    public void publishRedPacket(GrabRedPacketMessage message) {
        rabbitTemplate.convertAndSend(
                RabbitMqConfig.EXCHANGE,
                RabbitMqConfig.RED_PACKET_ROUTING,
                message);
    }
}
