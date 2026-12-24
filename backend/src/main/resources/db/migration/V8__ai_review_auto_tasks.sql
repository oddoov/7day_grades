ALTER TABLE ai_review_tasks
    ADD COLUMN mode VARCHAR(32) NOT NULL DEFAULT 'MANUAL_AI' AFTER teacher_guid,
    ADD COLUMN review_url VARCHAR(512) NULL AFTER mode,
    ADD COLUMN yj_type VARCHAR(32) NOT NULL DEFAULT 'yj' AFTER review_url,
    ADD COLUMN review_mode INT NOT NULL DEFAULT 0 AFTER yj_type,
    ADD COLUMN direction VARCHAR(16) NOT NULL DEFAULT '1' AFTER review_mode,
    ADD COLUMN current_view_index INT NOT NULL DEFAULT 0 AFTER direction,
    ADD COLUMN max_scripts INT NOT NULL DEFAULT 0 AFTER current_view_index,
    ADD COLUMN total_score DECIMAL(10,2) NULL AFTER failed_scripts,
    ADD COLUMN rubric_text TEXT NULL AFTER total_score,
    ADD COLUMN last_message VARCHAR(255) NULL AFTER rubric_text;

ALTER TABLE ai_review_results
    ADD COLUMN region_guid VARCHAR(128) NULL AFTER ai_review_task_id,
    ADD COLUMN response_guid VARCHAR(128) NULL AFTER region_guid,
    ADD COLUMN script_id INT NULL AFTER response_guid,
    ADD COLUMN view_index INT NULL AFTER script_id,
    ADD COLUMN image_url TEXT NULL AFTER view_index,
    ADD COLUMN submit_success BIT NOT NULL DEFAULT b'0' AFTER image_url,
    ADD COLUMN submit_message VARCHAR(255) NULL AFTER submit_success;

CREATE TABLE IF NOT EXISTS ai_review_task_logs (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    ai_review_task_id BIGINT NOT NULL,
    level VARCHAR(16) NOT NULL DEFAULT 'INFO',
    message VARCHAR(500) NOT NULL,
    view_index INT NULL,
    region_guid VARCHAR(128) NULL,
    score DECIMAL(6,2) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_ai_review_task_logs_task_created (ai_review_task_id, created_at)
);
