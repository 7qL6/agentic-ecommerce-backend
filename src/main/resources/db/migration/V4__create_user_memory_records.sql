CREATE TABLE user_memory_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id VARCHAR(64) NOT NULL,
    preferred_category VARCHAR(128),
    price_min DOUBLE,
    price_max DOUBLE,
    last_intent VARCHAR(64),
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_user_memory_record_user_id UNIQUE (user_id)
);

CREATE INDEX idx_user_memory_record_user_id
    ON user_memory_record (user_id);
