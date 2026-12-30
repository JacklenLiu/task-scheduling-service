package com.example.demo.mq;

import com.example.demo.entity.TaskStatus;
import com.example.demo.repository.TaskRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;
import org.apache.rocketmq.common.message.MessageExt;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.address=127.0.0.1")
class TaskConsumerIT {
    @Autowired TestRestTemplate http;
    @Autowired TaskRepository repository;
    @Autowired ObjectMapper mapper;
    @Value("${rocketmq.name-server}") String nameServer;
    @Value("${rocketmq.topic}") String topic;

    @Test
    void dispatchOnlyTheUncancelledTask() throws Exception {
        String run = UUID.randomUUID().toString();
        String active = "send-" + run;
        String cancelled = "cancel-" + run;
        var messages = new LinkedBlockingQueue<MessageExt>();
        var consumer = new DefaultMQPushConsumer("task-it-" + run);
        consumer.setNamesrvAddr(nameServer);
        // Include messages sent while the consumer is joining its group.
        consumer.setConsumeFromWhere(ConsumeFromWhere.CONSUME_FROM_TIMESTAMP);
        consumer.setConsumeTimestamp(LocalDateTime.now().minusMinutes(1)
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")));
        consumer.subscribe(topic, "*");
        consumer.registerMessageListener((MessageListenerConcurrently) (batch, context) -> {
            for (MessageExt message : batch) {
                if (active.equals(message.getKeys()) || cancelled.equals(message.getKeys())) {
                    messages.add(message);
                }
            }
            return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
        });

        try {
            consumer.start();
            Instant due = Instant.now().plusSeconds(5).truncatedTo(ChronoUnit.MILLIS);
            JsonNode payload = mapper.createObjectNode().put("message", "排程測試");
            for (String id : new String[]{cancelled, active}) {
                var request = Map.of("taskId", id, "executeAt", due, "payload", payload);
                var response = http.postForEntity("/tasks", request, JsonNode.class);
                assertEquals(HttpStatus.CREATED, response.getStatusCode());
                assertEquals("pending", response.getBody().path("status").asText());
            }
            var result = http.exchange("/tasks/{id}", HttpMethod.DELETE, null,
                    JsonNode.class, cancelled);
            assertEquals(HttpStatus.OK, result.getStatusCode());
            assertEquals("cancelled", result.getBody().path("status").asText());

            MessageExt received = messages.poll(40, TimeUnit.SECONDS);
            assertNotNull(received, "No matching message within 40 seconds");
            assertEquals(topic, received.getTopic());
            assertEquals(active, received.getKeys());
            assertTrue(received.getBornTimestamp() >= due.toEpochMilli(), "Sent before executeAt");
            JsonNode body = mapper.readTree(received.getBody());
            assertEquals(active, body.path("taskId").asText());
            assertEquals(due, Instant.parse(body.path("executeAt").asText()));
            assertFalse(Instant.parse(body.path("triggeredAt").asText()).isBefore(due));
            assertEquals(payload, body.path("payload"));
            System.out.printf("Received topic=%s taskId=%s msgId=%s%n",
                    topic, active, received.getMsgId());

            // The consumer may receive the message before the DB update commits.
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                    assertEquals(TaskStatus.TRIGGERED,
                            repository.findByTaskId(active).orElseThrow().status()));
            assertNull(messages.poll(4, TimeUnit.SECONDS), "Unexpected second message");
            assertEquals(TaskStatus.CANCELLED,
                    repository.findByTaskId(cancelled).orElseThrow().status());
        } finally {
            consumer.shutdown();
        }
    }
}
