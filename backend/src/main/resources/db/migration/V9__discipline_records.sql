CREATE TABLE IF NOT EXISTS discipline_records (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    class_room_id BIGINT NOT NULL,
    level VARCHAR(32) NOT NULL,
    content VARCHAR(1000) NOT NULL,
    deduct_score DECIMAL(8,2) NOT NULL DEFAULT 0,
    recorded_by_user_id BIGINT NOT NULL,
    recorded_by_name VARCHAR(64) NOT NULL,
    occurred_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_discipline_class_time (class_room_id, occurred_at),
    INDEX idx_discipline_student_time (student_id, occurred_at),
    INDEX idx_discipline_level (level)
);

CREATE TABLE IF NOT EXISTS discipline_notifications (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    discipline_record_id BIGINT NOT NULL,
    recipient_user_id BIGINT NULL,
    recipient_role VARCHAR(32),
    title VARCHAR(128) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    read_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_discipline_notice_recipient (recipient_user_id, created_at),
    INDEX idx_discipline_notice_record (discipline_record_id)
);
