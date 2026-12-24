SET @schema_name = DATABASE();

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = @schema_name
       AND table_name = 'grade_notifications'
       AND index_name = 'idx_grade_notice_dedupe'
       AND non_unique = 0) > 0,
    'DROP INDEX idx_grade_notice_dedupe ON grade_notifications',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = @schema_name
       AND table_name = 'grade_notifications'
       AND index_name = 'idx_grade_notice_dedupe') = 0,
    'CREATE INDEX idx_grade_notice_dedupe ON grade_notifications (exam_id, student_id, recipient_user_id, subject_key)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
