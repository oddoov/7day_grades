ALTER TABLE users
    MODIFY COLUMN role_type VARCHAR(32) NOT NULL;

UPDATE users
SET managed_class_room_id = NULL
WHERE role_type IN ('ADMIN', 'DIRECTOR');
