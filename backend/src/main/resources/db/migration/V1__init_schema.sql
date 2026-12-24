CREATE TABLE IF NOT EXISTS users (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(64) NOT NULL,
    email VARCHAR(128),
    phone VARCHAR(32),
    role_type VARCHAR(32) NOT NULL,
    enabled BIT NOT NULL DEFAULT b'1',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS class_rooms (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    grade_name VARCHAR(64) NOT NULL,
    class_name VARCHAR(64) NOT NULL,
    class_code VARCHAR(64) NOT NULL UNIQUE,
    head_teacher_id BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS students (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    student_code VARCHAR(64) NOT NULL UNIQUE,
    student_name VARCHAR(64) NOT NULL,
    gender VARCHAR(16),
    class_room_id BIGINT NOT NULL,
    parent_user_id BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS exams (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    exam_name VARCHAR(128) NOT NULL,
    exam_type VARCHAR(32) NOT NULL,
    grade_name VARCHAR(64) NOT NULL,
    exam_date DATE NOT NULL,
    external_guid VARCHAR(128),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS exam_scores (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    exam_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    chinese_score DECIMAL(6,2),
    math_score DECIMAL(6,2),
    english_score DECIMAL(6,2),
    physics_score DECIMAL(6,2),
    chemistry_score DECIMAL(6,2),
    biology_score DECIMAL(6,2),
    total_score DECIMAL(8,2),
    class_rank INT,
    grade_rank INT,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_exam_student (exam_id, student_id)
);

CREATE TABLE IF NOT EXISTS study_groups (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    class_room_id BIGINT NOT NULL,
    group_name VARCHAR(64) NOT NULL,
    color_token VARCHAR(32),
    created_by BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS study_group_members (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    study_group_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_group_student (study_group_id, student_id)
);

CREATE TABLE IF NOT EXISTS notification_provider_configs (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    provider_type VARCHAR(32) NOT NULL,
    provider_name VARCHAR(64) NOT NULL,
    smtp_host VARCHAR(128),
    smtp_port INT,
    smtp_username VARCHAR(128),
    smtp_password VARCHAR(255),
    sender_name VARCHAR(128),
    sender_email VARCHAR(128),
    enabled BIT NOT NULL DEFAULT b'0',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

INSERT INTO notification_provider_configs (
    provider_type, provider_name, smtp_host, smtp_port, smtp_username, smtp_password, sender_name, sender_email, enabled
)
SELECT 'TENCENT', '腾讯云 SMTP', 'smtp.qq.com', 465, '', '', '7DG成绩中心', '', b'0'
WHERE NOT EXISTS (
    SELECT 1 FROM notification_provider_configs WHERE provider_type = 'TENCENT'
);

INSERT INTO notification_provider_configs (
    provider_type, provider_name, smtp_host, smtp_port, smtp_username, smtp_password, sender_name, sender_email, enabled
)
SELECT 'ALIBABA', '阿里云 SMTP', 'smtpdm.aliyun.com', 465, '', '', '7DG成绩中心', '', b'0'
WHERE NOT EXISTS (
    SELECT 1 FROM notification_provider_configs WHERE provider_type = 'ALIBABA'
);
