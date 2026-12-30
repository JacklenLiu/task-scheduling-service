package com.example.demo.mq;

import com.example.demo.entity.ScheduledTask;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.client.exception.MQBrokerException;
import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.remoting.exception.RemotingException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class TaskProducer {

    private final DefaultMQProducer producer;
    private final ObjectMapper objectMapper;
    private final String topic;

    public TaskProducer(
            DefaultMQProducer producer,
            ObjectMapper objectMapper,
            @Value("${rocketmq.topic}") String topic) {

        this.producer = producer;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    // Publish a scheduled task and return its message ID.
    public String send(ScheduledTask task)
            throws JsonProcessingException,
            MQClientException,
            RemotingException,
            MQBrokerException,
            InterruptedException {

        TaskMessage event = new TaskMessage(
                task.taskId(),
                task.executeAt(),
                Instant.now(),
                task.payload()
        );

        Message message = new Message(
                topic,
                objectMapper.writeValueAsBytes(event)
        );

        message.setKeys(task.taskId());

        SendResult result = producer.send(message);

        if (result.getSendStatus() != SendStatus.SEND_OK) {
            throw new IllegalStateException(
                    "RocketMQ send status: " + result.getSendStatus()
            );
        }

        return result.getMsgId();
    }

    // Define the message format for downstream consumers.
    private record TaskMessage(
            String taskId,
            Instant executeAt,
            Instant triggeredAt,
            JsonNode payload
    ) {
    }
}

