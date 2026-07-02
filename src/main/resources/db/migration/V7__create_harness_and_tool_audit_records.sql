CREATE TABLE harness_run_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    run_id VARCHAR(64) NOT NULL UNIQUE,
    parent_run_id VARCHAR(64),
    workflow VARCHAR(32) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    query_text VARCHAR(2048) NOT NULL,
    status VARCHAR(32) NOT NULL,
    latency_ms DOUBLE NOT NULL,
    request_json CLOB NOT NULL,
    response_payload_json CLOB NOT NULL,
    trajectory_json CLOB NOT NULL,
    tool_traces_json CLOB NOT NULL,
    error_message VARCHAR(2048),
    created_at TIMESTAMP(6) NOT NULL
);

CREATE INDEX idx_harness_run_record_created_at
    ON harness_run_record (created_at);

CREATE INDEX idx_harness_run_record_user_created_at
    ON harness_run_record (user_id, created_at);

CREATE TABLE tool_audit_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    audit_id VARCHAR(64) NOT NULL UNIQUE,
    tool_name VARCHAR(128) NOT NULL,
    provider VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    decision VARCHAR(32) NOT NULL,
    reason VARCHAR(1024),
    arguments_json CLOB NOT NULL,
    output_summary CLOB,
    latency_ms DOUBLE NOT NULL,
    created_at TIMESTAMP(6) NOT NULL
);

CREATE INDEX idx_tool_audit_record_created_at
    ON tool_audit_record (created_at);

CREATE INDEX idx_tool_audit_record_tool_created_at
    ON tool_audit_record (tool_name, created_at);
