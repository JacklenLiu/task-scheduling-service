package com.example.demo.scheduler;

import com.example.demo.entity.ScheduledTask;
import com.example.demo.mq.TaskProducer;
import com.example.demo.repository.TaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class TaskDispatcher {

    private static final Logger log =
            LoggerFactory.getLogger(TaskDispatcher.class);

    private static final int BATCH_SIZE = 20;
    private static final int LEASE_SECONDS = 60;
    private static final int RETRY_SECONDS = 5;

    private final TaskRepository repository;
    private final TaskProducer producer;

    public TaskDispatcher(
            TaskRepository repository,
            TaskProducer producer) {

        this.repository = repository;
        this.producer = producer;
    }

    // Poll for tasks that are due for dispatch.
    @Scheduled(fixedDelay = 1000)
    public void poll() {

        for (ScheduledTask task : repository.findDueTasks(BATCH_SIZE)) {
            try {
                dispatch(task);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                log.error("Dispatch error for task {}", task.taskId(), e);
            }
        }
    }

    // Claim and dispatch a single task.
    private void dispatch(ScheduledTask task)
            throws InterruptedException {

        String token = UUID.randomUUID().toString();

        if (repository.claimTask(task.id(), token, LEASE_SECONDS) == 0) {
            return;
        }

        String messageId;

        try {
            messageId = producer.send(task);

        } catch (InterruptedException e) {
            throw e;

        } catch (Exception e) {
            log.warn("Send failed for task {}", task.taskId(), e);

            if (repository.scheduleRetry(
                    task.id(), token, RETRY_SECONDS) == 0) {

                log.warn("Lost claim before retry for task {}",
                        task.taskId());
            }

            return;
        }

        if (repository.markTriggered(task.id(), token) == 0) {

            log.warn("Lost claim after sending task {}, msgId={}",
                    task.taskId(), messageId);

            return;
        }

        log.info("Triggered task {}, msgId={}",
                task.taskId(), messageId);
    }
}
