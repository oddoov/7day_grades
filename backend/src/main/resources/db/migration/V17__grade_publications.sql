CREATE TABLE IF NOT EXISTS grade_publications (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    exam_id BIGINT NOT NULL UNIQUE,
    published_by_user_id BIGINT NOT NULL,
    published_by_name VARCHAR(64) NOT NULL,
    published_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_grade_publication_published_at (published_at),
    INDEX idx_grade_publication_publisher (published_by_user_id)
);

-- Existing explicit grants predate configurable access to these basic views.
UPDATE users
SET feature_permissions = CONCAT_WS(',', NULLIF(feature_permissions, ''), 'GRADE_VIEW', 'DISCIPLINE_VIEW')
WHERE feature_permissions IS NOT NULL;
