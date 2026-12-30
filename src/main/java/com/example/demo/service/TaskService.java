package com.example.demo.service;

import com.example.demo.dto.CreateTaskRequest;
import com.example.demo.dto.TaskResponse;
import com.example.demo.entity.ScheduledTask;
import com.example.demo.entity.TaskStatus;
import com.example.demo.repository.TaskRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.example.demo.cache.TaskCache;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.springframework.http.HttpStatus.*;

@Service
public class TaskService {

    private final TaskRepository repository;
    private final TaskCache taskCache;

    public TaskService(TaskRepository repository, TaskCache taskCache) {
        this.repository = repository;
        this.taskCache = taskCache;
    }

    // Create a new scheduled task.
    public TaskResponse create(CreateTaskRequest request) {

        Instant time = request.executeAt()
                .truncatedTo(ChronoUnit.MILLIS);

        if (!time.isAfter(Instant.now())) {
            throw new ResponseStatusException(
                    BAD_REQUEST,
                    "Execution time must be in the future"
            );
        }

        try {
            repository.insert(
                    request.taskId(),
                    time,
                    request.payload()
            );
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(
                    CONFLICT,
                    "Task ID already exists",
                    e
            );
        }

        return new TaskResponse(
                request.taskId(),
                time,
                request.payload(),
                TaskStatus.PENDING
        );
    }

    // Retrieve a task by its task ID.
    public TaskResponse get(String taskId) {
        return taskCache.get(taskId)
                .orElseGet(() -> {
                    TaskResponse task = getFromDatabase(taskId);
                    taskCache.put(task);
                    return task;
                });
    }



    // Cancel a pending task.
    @Transactional
    public TaskResponse cancel(String taskId) {

        int updated = repository.cancel(taskId);

        TaskResponse task = getFromDatabase(taskId);

        if (updated == 0 && task.status() != TaskStatus.CANCELLED) {
            throw new ResponseStatusException(
                    CONFLICT,
                    "Task cannot be cancelled"
            );
        }

        return task;
    }

    // Retrieve future pending tasks with pagination.
    @Transactional(readOnly = true)
    public TaskPage listPending(int page, int size) {

        Instant now = Instant.now()
                .truncatedTo(ChronoUnit.MILLIS);

        List<TaskResponse> items = repository
                .findPendingTasks(now, size, (long) page * size)
                .stream()
                .map(this::toResponse)
                .toList();

        return new TaskPage(
                items,
                page,
                size,
                repository.countPendingTasks(now)
        );
    }

    // Convert a database entity into an API response.
    private TaskResponse toResponse(ScheduledTask task) {
        return new TaskResponse(
                task.taskId(),
                task.executeAt(),
                task.payload(),
                task.status()
        );
    }

    public record TaskPage(
            List<TaskResponse> items,
            int page,
            int size,
            long total
    ) {
    }

    // Retrieve the latest task state directly from MySQL.
    private TaskResponse getFromDatabase(String taskId) {

        return repository.findByTaskId(taskId)
                .map(this::toResponse)
                .orElseThrow(() -> new ResponseStatusException(
                        NOT_FOUND,
                        "Task not found"
                ));
    }
}
