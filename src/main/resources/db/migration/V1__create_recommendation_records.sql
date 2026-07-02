CREATE TABLE recommendation_request_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    request_id VARCHAR(64) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    scene VARCHAR(64) NOT NULL,
    num_items INT NOT NULL,
    experiment_group VARCHAR(64) NOT NULL,
    total_latency_ms DOUBLE NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_recommendation_request_record_request_id UNIQUE (request_id)
);

CREATE TABLE recommendation_item_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    request_record_id BIGINT NOT NULL,
    position_index INT NOT NULL,
    product_id VARCHAR(64) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    category VARCHAR(128),
    price DOUBLE NOT NULL,
    brand VARCHAR(128),
    seller_id VARCHAR(64),
    score DOUBLE NOT NULL,
    tags_json TEXT,
    marketing_copy TEXT,
    CONSTRAINT fk_recommendation_item_record_request_record
        FOREIGN KEY (request_record_id) REFERENCES recommendation_request_record (id)
);

CREATE INDEX idx_recommendation_request_record_user_id
    ON recommendation_request_record (user_id);

CREATE INDEX idx_recommendation_item_record_request_record_id
    ON recommendation_item_record (request_record_id);
