package com.example.aixiaogou.mq;

import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Qualifier;

@Configuration
@ConditionalOnProperty(name = "mq.enabled", havingValue = "true")
public class RabbitMqConfig {
    @Bean DirectExchange orderEventExchange(@Value("${mq.exchange}") String name) {
        return new DirectExchange(name, true, false);
    }
    @Bean DirectExchange orderEventDeadLetterExchange(@Value("${mq.exchange}") String name) {
        return new DirectExchange(name + ".dlx", true, false);
    }
    @Bean Queue orderEventDeadLetterQueue(@Value("${mq.queue}") String name) {
        return QueueBuilder.durable(name + ".dead").build();
    }
    @Bean Queue orderEventQueue(@Value("${mq.queue}") String name,
                                @Value("${mq.exchange}") String exchange) {
        return QueueBuilder.durable(name)
                .withArgument("x-dead-letter-exchange", exchange + ".dlx")
                .withArgument("x-dead-letter-routing-key", name + ".dead")
                .build();
    }
    @Bean Binding orderEventBinding(@Qualifier("orderEventQueue") Queue queue,
                                    @Qualifier("orderEventExchange") DirectExchange exchange,
                                    @Value("${mq.routing-key}") String key) {
        return BindingBuilder.bind(queue).to(exchange).with(key);
    }
    @Bean Binding orderEventDeadLetterBinding(
            @Qualifier("orderEventDeadLetterQueue") Queue queue,
            @Qualifier("orderEventDeadLetterExchange") DirectExchange exchange,
            @Value("${mq.queue}") String queueName) {
        return BindingBuilder.bind(queue).to(exchange).with(queueName + ".dead");
    }
}
