CREATE TABLE IF NOT EXISTS site_content_settings (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    brand_name_zh VARCHAR(64),
    brand_name_en VARCHAR(64),
    sidebar_subtitle VARCHAR(255),
    login_eyebrow VARCHAR(64),
    login_title VARCHAR(255),
    login_description VARCHAR(500),
    dashboard_eyebrow VARCHAR(64),
    dashboard_title VARCHAR(255),
    dashboard_description VARCHAR(500),
    overview_title VARCHAR(128),
    overview_description VARCHAR(500),
    auth_title VARCHAR(128),
    auth_description VARCHAR(500),
    notify_title VARCHAR(128),
    notify_description VARCHAR(500),
    miniapp_title VARCHAR(128),
    miniapp_description VARCHAR(500),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

INSERT INTO site_content_settings (
    brand_name_zh,
    brand_name_en,
    sidebar_subtitle,
    login_eyebrow,
    login_title,
    login_description,
    dashboard_eyebrow,
    dashboard_title,
    dashboard_description,
    overview_title,
    overview_description,
    auth_title,
    auth_description,
    notify_title,
    notify_description,
    miniapp_title,
    miniapp_description
)
SELECT
    '付尚未来',
    'FUTSU',
    '付尚未来成绩分析平台',
    'FUTSU Studio',
    '付尚未来成绩分析与通知入口',
    '围绕成绩、分组、通知与家校触达打造统一入口，支持管理员、老师、学生、家长四类角色。',
    'FUTSU OS',
    '付尚未来成绩中台',
    '连接老师决策、学生成长与家校触达，让成绩分析、分组协同和通知能力统一落地。',
    '平台基线',
    '先把账号、成绩、通知和同步链路拉齐，后面才能稳定接小程序、短信和更多学校数据。',
    '角色与权限',
    '管理员负责全局配置，老师管理班级与小组，学生和家长只看与自己相关的数据。',
    '通知通道',
    '网页内切换腾讯云 SMTP / 阿里云 SMTP，并为短信、小程序订阅消息留扩展位。',
    'FUTSU 小程序',
    '登录后按角色自动查看数据，同一个班级也可以绑定多位老师账号。'
WHERE NOT EXISTS (
    SELECT 1 FROM site_content_settings
);
