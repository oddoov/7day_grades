CREATE TABLE IF NOT EXISTS review_accounts (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_user_id BIGINT NOT NULL,
    provider_code VARCHAR(32) NOT NULL,
    account_name VARCHAR(64) NOT NULL,
    login_name VARCHAR(128) NOT NULL,
    encrypted_password VARCHAR(512),
    base_url VARCHAR(255) NOT NULL,
    tenant_code VARCHAR(64),
    tenant_name VARCHAR(128),
    access_token VARCHAR(512),
    refresh_token VARCHAR(512),
    cookie_text TEXT,
    token_expires_at DATETIME NULL,
    last_login_at DATETIME NULL,
    last_sync_at DATETIME NULL,
    enabled BIT NOT NULL DEFAULT b'1',
    notes VARCHAR(255),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_review_account_owner_login (owner_user_id, provider_code, login_name)
);

CREATE TABLE IF NOT EXISTS ai_review_configs (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    provider_code VARCHAR(32) NOT NULL,
    provider_name VARCHAR(64) NOT NULL,
    api_base_url VARCHAR(255) NOT NULL,
    api_key_ciphertext VARCHAR(512),
    model_name VARCHAR(128) NOT NULL,
    enabled BIT NOT NULL DEFAULT b'0',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_ai_review_provider_code (provider_code)
);

CREATE TABLE IF NOT EXISTS ai_review_tasks (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    review_account_id BIGINT NOT NULL,
    created_by_user_id BIGINT NOT NULL,
    exam_guid VARCHAR(128) NOT NULL,
    exam_name VARCHAR(128) NOT NULL,
    subject_name VARCHAR(64) NOT NULL,
    task_code VARCHAR(64),
    teacher_guid VARCHAR(128),
    status VARCHAR(32) NOT NULL,
    total_scripts INT NOT NULL DEFAULT 0,
    processed_scripts INT NOT NULL DEFAULT 0,
    failed_scripts INT NOT NULL DEFAULT 0,
    started_at DATETIME NULL,
    finished_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS ai_review_results (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    ai_review_task_id BIGINT NOT NULL,
    student_code VARCHAR(64),
    student_name VARCHAR(64),
    class_name VARCHAR(64),
    suggested_score DECIMAL(6,2),
    final_score DECIMAL(6,2),
    plagiarism_flag BIT NOT NULL DEFAULT b'0',
    plagiarism_reason VARCHAR(255),
    copied_segments TEXT,
    review_comment TEXT,
    rubric_breakdown TEXT,
    source_payload_json LONGTEXT,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);
