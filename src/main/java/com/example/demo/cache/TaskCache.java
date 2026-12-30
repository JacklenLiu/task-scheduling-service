package com.example.demo.cache;

import com.example.demo.dto.TaskResponse;
import com.example.demo.entity.TaskStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

@Component
public class TaskCache {

    private static final Logger log =
            LoggerFactory.getLogger(TaskCache.class);

    private static final String KEY_PREFIX = "task:detail:";
    private static final Duration TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public TaskCache(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper) {

        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    // Retrieve a cached task by its task ID.
    public Optional<TaskResponse> get(String taskId) {

        try {
            String json = redisTemplate.opsForValue()
                    .get(KEY_PREFIX + taskId);

            if (json == null) {
                return Optional.empty();
            }

            return Optional.ofNullable(
                    objectMapper.readValue(json, TaskResponse.class)
            );

        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("Failed to read task cache for {}", taskId, e);
            return Optional.empty();
        }
    }

    // Cache only tasks that have reached a terminal state.
    public void put(TaskResponse task) {

        if (task.status() != TaskStatus.TRIGGERED
                && task.status() != TaskStatus.CANCELLED
                && task.status() != TaskStatus.FAILED) {
            return;
        }

        try {
            String json = objectMapper.writeValueAsString(task);

            redisTemplate.opsForValue().set(
                    KEY_PREFIX + task.taskId(),
                    json,
                    TTL
            );

        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("Failed to cache task {}", task.taskId(), e);
        }
    }
}
