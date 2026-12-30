package com.example.demo.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.*;

import java.time.Instant;


public record CreateTaskRequest(

        @NotBlank
        @Size(max = 128)
        @Pattern(regexp = "[A-Za-z0-9_-]+")
        String taskId,

        @NotNull
        @Future
        Instant executeAt,

        @NotNull
        JsonNode payload
) {

    public CreateTaskRequest {
       if (payload != null && payload.isNull()) {
             payload = null;
            }
    }
}