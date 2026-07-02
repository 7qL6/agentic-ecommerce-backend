ALTER TABLE harness_run_record
    ADD COLUMN trace_id VARCHAR(64);

CREATE INDEX idx_harness_run_record_trace_id
    ON harness_run_record (trace_id);

ALTER TABLE tool_audit_record
    ADD COLUMN trace_id VARCHAR(64);

CREATE INDEX idx_tool_audit_record_trace_id
    ON tool_audit_record (trace_id);

ALTER TABLE user_memory_event_record
    ADD COLUMN trace_id VARCHAR(64);

CREATE INDEX idx_user_memory_event_record_trace_id
    ON user_memory_event_record (trace_id);
