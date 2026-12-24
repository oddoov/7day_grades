ALTER TABLE exam_scores
    ADD COLUMN student_code_snapshot VARCHAR(64) NULL AFTER student_id,
    ADD COLUMN student_name_snapshot VARCHAR(64) NULL AFTER student_code_snapshot,
    ADD COLUMN class_name_snapshot VARCHAR(64) NULL AFTER student_name_snapshot;

UPDATE exam_scores es
JOIN students s ON s.id = es.student_id
JOIN class_rooms c ON c.id = s.class_room_id
SET es.student_code_snapshot = s.student_code,
    es.student_name_snapshot = s.student_name,
    es.class_name_snapshot = c.class_name
WHERE es.student_code_snapshot IS NULL
   OR es.student_name_snapshot IS NULL
   OR es.class_name_snapshot IS NULL;
