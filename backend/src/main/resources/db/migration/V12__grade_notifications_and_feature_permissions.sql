SET @schema_name = DATABASE();

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @schema_name AND table_name = 'users' AND column_name = 'feature_permissions') = 0,
    'ALTER TABLE users ADD COLUMN feature_permissions VARCHAR(1000) NULL AFTER managed_class_room_id',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @schema_name AND table_name = 'users' AND column_name = 'wechat_grade_notice_enabled') = 0,
    'ALTER TABLE users ADD COLUMN wechat_grade_notice_enabled BIT NOT NULL DEFAULT b''0'' AFTER wechat_subscribed_at',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @schema_name AND table_name = 'users' AND column_name = 'wechat_grade_subscribed_at') = 0,
    'ALTER TABLE users ADD COLUMN wechat_grade_subscribed_at DATETIME NULL AFTER wechat_grade_notice_enabled',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS grade_notifications (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    exam_id BIGINT NULL,
    exam_score_id BIGINT NULL,
    student_id BIGINT NULL,
    recipient_user_id BIGINT NULL,
    recipient_role VARCHAR(32) NULL,
    exam_name VARCHAR(128) NOT NULL,
    class_name VARCHAR(64) NULL,
    student_name VARCHAR(64) NULL,
    student_code VARCHAR(64) NULL,
    subject_key VARCHAR(32) NULL,
    subject_label VARCHAR(32) NULL,
    score_text VARCHAR(64) NULL,
    rank_text VARCHAR(128) NULL,
    title VARCHAR(128) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    mini_program_status VARCHAR(32) NULL,
    mini_program_template_id VARCHAR(128) NULL,
    mini_program_sent_at DATETIME NULL,
    mini_program_error VARCHAR(512) NULL,
    created_by_user_id BIGINT NULL,
    created_by_name VARCHAR(64) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_grade_notice_recipient_created (recipient_user_id, created_at),
    INDEX idx_grade_notice_exam_created (exam_id, created_at),
    INDEX idx_grade_notice_student_created (student_id, created_at),
    INDEX idx_grade_notice_status_created (mini_program_status, created_at)
);
