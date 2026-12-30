package com.example.demo.controller;

import com.example.demo.dto.CreateTaskRequest;
import com.example.demo.dto.TaskResponse;
import com.example.demo.service.TaskService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/tasks")
public class TaskController {

    private final TaskService service;

    public TaskController(TaskService service) {
        this.service = service;
    }

    // Create a scheduled task.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse create(
            @Valid @RequestBody CreateTaskRequest request) {

        return service.create(request);
    }

    // Get a task by its task ID.
    @GetMapping("/{taskId}")
    public TaskResponse get(@PathVariable String taskId) {

        return service.get(taskId);
    }

    // Cancel a scheduled task.
    @DeleteMapping("/{taskId}")
    public TaskResponse cancel(@PathVariable String taskId) {

        return service.cancel(taskId);
    }

    // List future pending tasks.
    @GetMapping
    public TaskService.TaskPage list(
            @RequestParam
            @Pattern(regexp = "pending") String status,

            @RequestParam(defaultValue = "0")
            @Min(0) int page,

            @RequestParam(defaultValue = "20")
            @Min(1) @Max(100) int size) {

        return service.listPending(page, size);
    }
}

