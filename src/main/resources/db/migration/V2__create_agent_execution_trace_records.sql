CREATE TABLE agent_execution_trace_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    request_record_id BIGINT NOT NULL,
    request_id VARCHAR(64) NOT NULL,
    agent_name VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    latency_ms DOUBLE NOT NULL,
    error_message TEXT,
    fallback_used BOOLEAN NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT fk_agent_execution_trace_record_request_record
        FOREIGN KEY (request_record_id) REFERENCES recommendation_request_record (id)
);

CREATE INDEX idx_agent_execution_trace_record_request_record_id
    ON agent_execution_trace_record (request_record_id);

CREATE INDEX idx_agent_execution_trace_record_request_id
    ON agent_execution_trace_record (request_id);
