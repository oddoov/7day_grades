ALTER TABLE users
    ADD COLUMN student_id BIGINT NULL AFTER role_type,
    ADD COLUMN managed_class_room_id BIGINT NULL AFTER student_id;
