package com.example.demo.config;

import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RocketMqConfig {

    @Bean(initMethod = "start", destroyMethod = "shutdown")
    public DefaultMQProducer taskProducerClient(
            @Value("${rocketmq.name-server}") String nameServer,
            @Value("${rocketmq.producer-group}") String group) {

        DefaultMQProducer producer = new DefaultMQProducer(group);

        producer.setNamesrvAddr(nameServer);
        producer.setSendMsgTimeout(3000);
        producer.setRetryTimesWhenSendFailed(0);

        return producer;
    }
}
