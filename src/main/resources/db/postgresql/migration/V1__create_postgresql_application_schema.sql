CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE recommendation_request_record (
    id BIGSERIAL PRIMARY KEY,
    request_id VARCHAR(64) NOT NULL UNIQUE,
    user_id VARCHAR(64) NOT NULL,
    scene VARCHAR(64) NOT NULL,
    num_items INTEGER NOT NULL,
    experiment_group VARCHAR(64) NOT NULL,
    total_latency_ms DOUBLE PRECISION NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE recommendation_item_record (
    id BIGSERIAL PRIMARY KEY,
    request_record_id BIGINT NOT NULL REFERENCES recommendation_request_record(id) ON DELETE CASCADE,
    position_index INTEGER NOT NULL,
    product_id VARCHAR(64) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    category VARCHAR(128),
    price DOUBLE PRECISION NOT NULL,
    brand VARCHAR(128),
    seller_id VARCHAR(64),
    stock INTEGER NOT NULL,
    score DOUBLE PRECISION NOT NULL,
    tags_json TEXT,
    marketing_copy TEXT
);

CREATE TABLE agent_execution_trace_record (
    id BIGSERIAL PRIMARY KEY,
    request_record_id BIGINT NOT NULL REFERENCES recommendation_request_record(id) ON DELETE CASCADE,
    request_id VARCHAR(64) NOT NULL,
    agent_name VARCHAR(64) NOT NULL,
    stage VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    latency_ms DOUBLE PRECISION NOT NULL,
    error_message TEXT,
    fallback_used BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_agent_execution_trace_request_id
    ON agent_execution_trace_record (request_id);

CREATE TABLE user_memory_record (
    id BIGSERIAL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL UNIQUE,
    preferred_category VARCHAR(128),
    price_min DOUBLE PRECISION,
    price_max DOUBLE PRECISION,
    last_intent VARCHAR(64),
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE user_feedback_record (
    id BIGSERIAL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    request_id VARCHAR(64) NOT NULL,
    product_id VARCHAR(64) NOT NULL,
    feedback_type VARCHAR(32) NOT NULL,
    product_category VARCHAR(128),
    product_price DOUBLE PRECISION,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_user_feedback_record_user_time
    ON user_feedback_record (user_id, created_at);

CREATE TABLE user_memory_event_record (
    id BIGSERIAL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    source VARCHAR(64) NOT NULL,
    trace_id VARCHAR(64),
    summary VARCHAR(1024) NOT NULL,
    confidence DOUBLE PRECISION,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_user_memory_event_record_user_time
    ON user_memory_event_record (user_id, created_at);

CREATE INDEX idx_user_memory_event_record_trace_id
    ON user_memory_event_record (trace_id);

CREATE TABLE user_preference_fact_record (
    id BIGSERIAL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    fact_type VARCHAR(64) NOT NULL,
    fact_key VARCHAR(128) NOT NULL,
    fact_value VARCHAR(512) NOT NULL,
    confidence DOUBLE PRECISION,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_user_preference_fact UNIQUE (user_id, fact_type, fact_key)
);

CREATE INDEX idx_user_preference_fact_record_user_time
    ON user_preference_fact_record (user_id, updated_at);

CREATE TABLE harness_run_record (
    id BIGSERIAL PRIMARY KEY,
    run_id VARCHAR(64) NOT NULL UNIQUE,
    parent_run_id VARCHAR(64),
    trace_id VARCHAR(64),
    workflow VARCHAR(32) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    query_text VARCHAR(2048) NOT NULL,
    status VARCHAR(32) NOT NULL,
    latency_ms DOUBLE PRECISION NOT NULL,
    request_json TEXT NOT NULL,
    response_payload_json TEXT NOT NULL,
    trajectory_json TEXT NOT NULL,
    tool_traces_json TEXT NOT NULL,
    error_message VARCHAR(2048),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_harness_run_record_created_at
    ON harness_run_record (created_at);

CREATE INDEX idx_harness_run_record_user_created_at
    ON harness_run_record (user_id, created_at);

CREATE INDEX idx_harness_run_record_trace_id
    ON harness_run_record (trace_id);

CREATE TABLE tool_audit_record (
    id BIGSERIAL PRIMARY KEY,
    audit_id VARCHAR(64) NOT NULL UNIQUE,
    trace_id VARCHAR(64),
    tool_name VARCHAR(128) NOT NULL,
    provider VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    decision VARCHAR(32) NOT NULL,
    reason VARCHAR(1024),
    arguments_json TEXT NOT NULL,
    output_summary TEXT,
    latency_ms DOUBLE PRECISION NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_tool_audit_record_created_at
    ON tool_audit_record (created_at);

CREATE INDEX idx_tool_audit_record_tool_created_at
    ON tool_audit_record (tool_name, created_at);

CREATE INDEX idx_tool_audit_record_trace_id
    ON tool_audit_record (trace_id);

CREATE TABLE operation_trace_record (
    id BIGSERIAL PRIMARY KEY,
    trace_id VARCHAR(64) NOT NULL,
    span_id VARCHAR(64) NOT NULL,
    parent_span_id VARCHAR(64),
    operation_name VARCHAR(128) NOT NULL,
    component VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    latency_ms DOUBLE PRECISION NOT NULL,
    attributes_json TEXT,
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_operation_trace_record_trace_id
    ON operation_trace_record (trace_id);

CREATE INDEX idx_operation_trace_record_created_at
    ON operation_trace_record (created_at);

CREATE TABLE user_task_memory_record (
    id BIGSERIAL PRIMARY KEY,
    task_id VARCHAR(64) NOT NULL UNIQUE,
    user_id VARCHAR(64) NOT NULL,
    trace_id VARCHAR(64),
    goal VARCHAR(1024) NOT NULL,
    workflow VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    outcome_summary VARCHAR(1024) NOT NULL,
    next_action VARCHAR(512),
    importance DOUBLE PRECISION NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_user_task_memory_record_user_time
    ON user_task_memory_record (user_id, updated_at);

CREATE INDEX idx_user_task_memory_record_trace_id
    ON user_task_memory_record (trace_id);

CREATE TABLE rag_knowledge_chunk (
    chunk_id VARCHAR(128) PRIMARY KEY,
    source_type VARCHAR(64) NOT NULL,
    title VARCHAR(512) NOT NULL,
    product_id VARCHAR(64),
    content TEXT NOT NULL,
    tags_json TEXT NOT NULL,
    embedding vector(1536) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_rag_knowledge_chunk_source_type
    ON rag_knowledge_chunk (source_type);
