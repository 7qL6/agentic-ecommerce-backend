CREATE TABLE user_feedback_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id VARCHAR(64) NOT NULL,
    request_id VARCHAR(64) NOT NULL,
    product_id VARCHAR(64) NOT NULL,
    feedback_type VARCHAR(32) NOT NULL,
    product_category VARCHAR(128),
    product_price DOUBLE,
    created_at TIMESTAMP(6) NOT NULL
);

CREATE INDEX idx_user_feedback_record_user_id
    ON user_feedback_record (user_id);

CREATE INDEX idx_user_feedback_record_request_id
    ON user_feedback_record (request_id);
