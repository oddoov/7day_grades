ALTER TABLE users
    ADD COLUMN wechat_openid VARCHAR(128) NULL AFTER phone,
    ADD COLUMN wechat_unionid VARCHAR(128) NULL AFTER wechat_openid,
    ADD COLUMN wechat_nickname VARCHAR(128) NULL AFTER wechat_unionid,
    ADD COLUMN wechat_avatar_url VARCHAR(512) NULL AFTER wechat_nickname,
    ADD COLUMN wechat_bound_at DATETIME NULL AFTER wechat_avatar_url,
    ADD COLUMN wechat_discipline_notice_enabled BIT NOT NULL DEFAULT b'0' AFTER wechat_bound_at,
    ADD COLUMN wechat_subscribed_at DATETIME NULL AFTER wechat_discipline_notice_enabled,
    ADD UNIQUE KEY uk_users_wechat_openid (wechat_openid);

ALTER TABLE discipline_notifications
    ADD COLUMN mini_program_status VARCHAR(32) NULL AFTER read_at,
    ADD COLUMN mini_program_template_id VARCHAR(128) NULL AFTER mini_program_status,
    ADD COLUMN mini_program_sent_at DATETIME NULL AFTER mini_program_template_id,
    ADD COLUMN mini_program_error VARCHAR(512) NULL AFTER mini_program_sent_at;
