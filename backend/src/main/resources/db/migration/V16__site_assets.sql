CREATE TABLE IF NOT EXISTS site_assets (
    kind VARCHAR(16) NOT NULL PRIMARY KEY,
    image_data MEDIUMBLOB NOT NULL,
    revision VARCHAR(64) NOT NULL,
    updated_at DATETIME(6) NOT NULL
);
