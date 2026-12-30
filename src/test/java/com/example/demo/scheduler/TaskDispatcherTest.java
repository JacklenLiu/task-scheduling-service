package com.example.demo.scheduler;

import com.example.demo.entity.ScheduledTask;
import com.example.demo.entity.TaskStatus;
import com.example.demo.mq.TaskProducer;
import com.example.demo.repository.TaskRepository;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.*;

class TaskDispatcherTest {

    private final TaskRepository repository = mock(TaskRepository.class);
    private final TaskProducer producer = mock(TaskProducer.class);
    private final TaskDispatcher dispatcher = new TaskDispatcher(repository, producer);

    private ScheduledTask dueTask(TaskStatus status, int retries) {
        Instant due = Instant.now().minusSeconds(1);
        ScheduledTask task = new ScheduledTask(
                1L, "test-1", due, JsonNodeFactory.instance.objectNode(),
                status, retries, due, null, due, due);
        when(repository.findDueTasks(20)).thenReturn(List.of(task));
        return task;
    }

    @Test
    void skipTaskWhenAnotherWorkerClaimsIt() {
        dueTask(TaskStatus.PENDING, 0);
        when(repository.claimTask(eq(1L), anyString(), eq(60), eq(10))).thenReturn(0);

        dispatcher.poll();

        verify(repository).claimTask(eq(1L), anyString(), eq(60), eq(10));
        verifyNoInteractions(producer);
    }

    @Test
    void markTriggeredWhenRetrySucceeds() throws Exception {
        ScheduledTask task = dueTask(TaskStatus.PROCESSING, 1);
        var token = ArgumentCaptor.forClass(String.class);
        when(repository.claimTask(eq(1L), anyString(), eq(60), eq(10))).thenReturn(1);
        when(producer.send(task)).thenReturn("msg-1");
        when(repository.markTriggered(eq(1L), anyString())).thenReturn(1);

        dispatcher.poll();

        verify(repository).claimTask(eq(1L), token.capture(), eq(60), eq(10));
        verify(producer).send(task);
        verify(repository).markTriggered(1L, token.getValue());
        verify(repository, never()).handleSendFailure(anyLong(), anyString(), anyInt());
    }

    @Test
    void handleSendFailureWithoutMarkingTriggered() throws Exception {
        ScheduledTask task = dueTask(TaskStatus.PENDING, 0);
        var token = ArgumentCaptor.forClass(String.class);
        when(repository.claimTask(eq(1L), anyString(), eq(60), eq(10))).thenReturn(1);
        when(producer.send(task)).thenThrow(new IllegalStateException("Simulated MQ failure"));
        when(repository.handleSendFailure(eq(1L), anyString(), eq(10))).thenReturn(1);

        dispatcher.poll();

        verify(repository).claimTask(eq(1L), token.capture(), eq(60), eq(10));
        verify(producer).send(task);
        verify(repository).handleSendFailure(1L, token.getValue(), 10);
        verify(repository, never()).markTriggered(anyLong(), anyString());
    }

    @Test
    void stopDispatchingAfterFinalLeaseExpires() {
        dueTask(TaskStatus.PROCESSING, 10);
        when(repository.markExpiredTaskFailed(1L, 10)).thenReturn(1);

        dispatcher.poll();

        verify(repository).markExpiredTaskFailed(1L, 10);
        verify(repository, never()).claimTask(anyLong(), anyString(), anyInt(), anyInt());
        verifyNoInteractions(producer);
    }
}
