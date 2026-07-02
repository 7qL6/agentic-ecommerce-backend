CREATE TABLE user_memory_event_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    source VARCHAR(64) NOT NULL,
    summary VARCHAR(1024) NOT NULL,
    confidence DOUBLE,
    created_at TIMESTAMP(6) NOT NULL
);

CREATE INDEX idx_user_memory_event_record_user_time
    ON user_memory_event_record (user_id, created_at);

CREATE TABLE user_preference_fact_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id VARCHAR(64) NOT NULL,
    fact_type VARCHAR(64) NOT NULL,
    fact_key VARCHAR(128) NOT NULL,
    fact_value VARCHAR(512) NOT NULL,
    confidence DOUBLE,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_user_preference_fact UNIQUE (user_id, fact_type, fact_key)
);

CREATE INDEX idx_user_preference_fact_record_user_time
    ON user_preference_fact_record (user_id, updated_at);
