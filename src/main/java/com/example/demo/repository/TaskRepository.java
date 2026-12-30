package com.example.demo.repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.example.demo.entity.ScheduledTask;
import com.example.demo.entity.TaskStatus;
import com.fasterxml.jackson.core.JsonProcessingException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.sql.ResultSet;
import java.sql.SQLException;


@Repository
public class TaskRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public TaskRepository(JdbcTemplate jdbcTemplate,
                          ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public int insert(String taskId, Instant executeAt, JsonNode payload) {
        String sql = """
            INSERT INTO scheduled_task (
                task_id,
                execute_at,
                payload,
                next_attempt_at
            ) VALUES (?, ?, ?, ?)
            """;

        LocalDateTime executeTime =
                LocalDateTime.ofInstant(executeAt, ZoneOffset.UTC);

        return jdbcTemplate.update(
                sql,
                taskId,
                executeTime,
                payload.toString(),
                executeTime
        );
    }
    // Find a task by its unique task ID.
    public Optional<ScheduledTask> findByTaskId(String taskId) {
        String sql = """
                SELECT *
                FROM scheduled_task
                WHERE task_id = ?
                """;

        return jdbcTemplate.query(sql, this::mapRow, taskId)
                .stream()
                .findFirst();
    }

    // Find future pending tasks with pagination.
    public List<ScheduledTask> findPendingTasks(
            Instant now, int limit, long offset) {

        String sql = """
                SELECT *
                FROM scheduled_task
                WHERE status = 'PENDING'
                  AND execute_at > ?
                ORDER BY execute_at ASC, id ASC
                LIMIT ? OFFSET ?
                """;

        return jdbcTemplate.query(
                sql,
                this::mapRow,
                LocalDateTime.ofInstant(now, ZoneOffset.UTC),
                limit,
                offset
        );
    }

    // Count future pending tasks.
    public long countPendingTasks(Instant now) {
        String sql = """
                SELECT COUNT(*)
                FROM scheduled_task
                WHERE status = 'PENDING'
                  AND execute_at > ?
                """;

        Long count = jdbcTemplate.queryForObject(
                sql,
                Long.class,
                LocalDateTime.ofInstant(now, ZoneOffset.UTC)
        );

        return count == null ? 0L : count;
    }

    // Cancel a task only if it is still pending.
    public int cancel(String taskId) {
        String sql = """
                UPDATE scheduled_task
                SET status = 'CANCELLED'
                WHERE task_id = ?
                  AND status = 'PENDING'
                """;

        return jdbcTemplate.update(sql, taskId);
    }

    // Find tasks that are due for dispatch or retry.
    public List<ScheduledTask> findDueTasks(int limit) {
        String sql = """
                SELECT *
                FROM scheduled_task
                WHERE status IN ('PENDING', 'PROCESSING')
                  AND execute_at <= UTC_TIMESTAMP(3)
                  AND next_attempt_at <= UTC_TIMESTAMP(3)
                ORDER BY next_attempt_at ASC, id ASC
                LIMIT ?
                """;

        return jdbcTemplate.query(sql, this::mapRow, limit);
    }

    // Claim a task and set its lease expiration time.
    public int claimTask(Long id, String claimToken, int leaseSeconds) {
        String sql = """
                UPDATE scheduled_task
                SET status = 'PROCESSING',
                    claim_token = ?,
                    next_attempt_at = TIMESTAMPADD(
                        SECOND, ?, UTC_TIMESTAMP(3)
                    )
                WHERE id = ?
                  AND status IN ('PENDING', 'PROCESSING')
                  AND execute_at <= UTC_TIMESTAMP(3)
                  AND next_attempt_at <= UTC_TIMESTAMP(3)
                """;

        return jdbcTemplate.update(
                sql,
                claimToken,
                leaseSeconds,
                id
        );
    }

    // Mark a task as triggered after successful MQ dispatch.
    public int markTriggered(Long id, String claimToken) {
        String sql = """
                UPDATE scheduled_task
                SET status = 'TRIGGERED',
                    claim_token = NULL
                WHERE id = ?
                  AND status = 'PROCESSING'
                  AND claim_token = ?
                """;

        return jdbcTemplate.update(sql, id, claimToken);
    }

    // Schedule the next retry without reopening cancellation.
    public int scheduleRetry(Long id, String claimToken, int delaySeconds) {
        String sql = """
                UPDATE scheduled_task
                SET retry_count = retry_count + 1,
                    claim_token = NULL,
                    next_attempt_at = TIMESTAMPADD(
                        SECOND, ?, UTC_TIMESTAMP(3)
                    )
                WHERE id = ?
                  AND status = 'PROCESSING'
                  AND claim_token = ?
                """;

        return jdbcTemplate.update(
                sql,
                delaySeconds,
                id,
                claimToken
        );
    }

    // Map a database row to a ScheduledTask record.
    private ScheduledTask mapRow(ResultSet rs, int rowNum)
            throws SQLException {

        try {
            return new ScheduledTask(
                    rs.getLong("id"),
                    rs.getString("task_id"),
                    rs.getObject("execute_at", LocalDateTime.class)
                            .toInstant(ZoneOffset.UTC),
                    objectMapper.readTree(rs.getString("payload")),
                    TaskStatus.valueOf(rs.getString("status")),
                    rs.getInt("retry_count"),
                    rs.getObject("next_attempt_at", LocalDateTime.class)
                            .toInstant(ZoneOffset.UTC),
                    rs.getString("claim_token"),
                    rs.getObject("created_at", LocalDateTime.class)
                            .toInstant(ZoneOffset.UTC),
                    rs.getObject("updated_at", LocalDateTime.class)
                            .toInstant(ZoneOffset.UTC)
            );
        } catch (JsonProcessingException e) {
            throw new SQLException("Failed to parse task payload", e);
        }
    }
}
