package com.demo.coupon.config;

import com.demo.coupon.mq.GrabCouponMessage;
import com.demo.coupon.mq.GrabRedPacketMessage;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;

@Configuration
@EnableRabbit
@ConditionalOnProperty(name = "app.mq.enabled", havingValue = "true", matchIfMissing = true)
public class RabbitMqConfig {

    public static final String EXCHANGE = "grab.direct";
    public static final String COUPON_QUEUE = "grab.coupon.queue";
    public static final String RED_PACKET_QUEUE = "grab.redpacket.queue";
    public static final String COUPON_DLQ = "grab.coupon.dlq";
    public static final String RED_PACKET_DLQ = "grab.redpacket.dlq";
    public static final String COUPON_ROUTING = "grab.coupon";
    public static final String RED_PACKET_ROUTING = "grab.redpacket";

    @Bean
    public DirectExchange grabExchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    @Bean
    public Queue couponDlq() {
        return QueueBuilder.durable(COUPON_DLQ).build();
    }

    @Bean
    public Queue redPacketDlq() {
        return QueueBuilder.durable(RED_PACKET_DLQ).build();
    }

    @Bean
    public Queue couponQueue() {
        return QueueBuilder.durable(COUPON_QUEUE)
                .withArgument("x-dead-letter-exchange", "")
                .withArgument("x-dead-letter-routing-key", COUPON_DLQ)
                .build();
    }

    @Bean
    public Queue redPacketQueue() {
        return QueueBuilder.durable(RED_PACKET_QUEUE)
                .withArgument("x-dead-letter-exchange", "")
                .withArgument("x-dead-letter-routing-key", RED_PACKET_DLQ)
                .build();
    }

    @Bean
    public Binding couponBinding(Queue couponQueue, DirectExchange grabExchange) {
        return BindingBuilder.bind(couponQueue).to(grabExchange).with(COUPON_ROUTING);
    }

    @Bean
    public Binding redPacketBinding(Queue redPacketQueue, DirectExchange grabExchange) {
        return BindingBuilder.bind(redPacketQueue).to(grabExchange).with(RED_PACKET_ROUTING);
    }

    @Bean
    public MessageConverter jacksonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory,
                                         MessageConverter jacksonMessageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jacksonMessageConverter);
        return template;
    }
}
