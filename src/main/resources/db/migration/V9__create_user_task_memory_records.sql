CREATE TABLE user_task_memory_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_id VARCHAR(64) NOT NULL UNIQUE,
    user_id VARCHAR(64) NOT NULL,
    trace_id VARCHAR(64),
    goal VARCHAR(1024) NOT NULL,
    workflow VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    outcome_summary VARCHAR(1024) NOT NULL,
    next_action VARCHAR(512),
    importance DOUBLE NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL
);

CREATE INDEX idx_user_task_memory_record_user_time
    ON user_task_memory_record (user_id, updated_at);

CREATE INDEX idx_user_task_memory_record_trace_id
    ON user_task_memory_record (trace_id);
