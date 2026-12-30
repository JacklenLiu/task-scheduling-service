
-- Stores scheduled tasks and their current execution status.
CREATE TABLE IF NOT EXISTS scheduled_task (
    id BIGINT NOT NULL AUTO_INCREMENT,
    task_id VARCHAR(128) NOT NULL,
    execute_at DATETIME(3) NOT NULL,
    payload JSON NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    retry_count INT NOT NULL DEFAULT 0,   -- Number of retry attempts after the initial dispatch fails.
    next_attempt_at DATETIME(3) NOT NULL, -- Earliest time at which the scheduler can attempt to dispatch the task.
    claim_token VARCHAR(36) DEFAULT NULL, -- Unique token identifying the current claim on the task.

    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),

    PRIMARY KEY (id),
    UNIQUE KEY uk_task_id (task_id),
    KEY idx_status_execute (status, execute_at),
    KEY idx_status_attempt (status, next_attempt_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
COLLATE=utf8mb4_0900_bin;