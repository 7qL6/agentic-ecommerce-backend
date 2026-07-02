ALTER TABLE recommendation_item_record
    ADD COLUMN stock INT NOT NULL DEFAULT 0;

ALTER TABLE agent_execution_trace_record
    ADD COLUMN stage VARCHAR(64) NOT NULL DEFAULT 'unknown';
