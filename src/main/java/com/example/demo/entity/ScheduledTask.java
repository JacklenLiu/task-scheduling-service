package com.example.demo.entity;

import java.time.Instant;
import com.fasterxml.jackson.databind.JsonNode;

public record ScheduledTask(
        Long id,
        String taskId,
        Instant executeAt,
        JsonNode payload,
        TaskStatus status,
        int retryCount,
        Instant nextAttemptAt,
        String claimToken,
        Instant createdAt,
        Instant updatedAt
) {
}
