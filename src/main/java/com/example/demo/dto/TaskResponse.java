package com.example.demo.dto;

import com.example.demo.entity.TaskStatus;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;

public record TaskResponse(
        String taskId,
        Instant executeAt,
        JsonNode payload,
        TaskStatus status
) {
}
