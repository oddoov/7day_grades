SET @schema_name = DATABASE();

DELETE duplicate_notice
FROM grade_notifications duplicate_notice
JOIN grade_notifications kept_notice
  ON kept_notice.exam_id <=> duplicate_notice.exam_id
 AND kept_notice.student_id <=> duplicate_notice.student_id
 AND kept_notice.recipient_user_id <=> duplicate_notice.recipient_user_id
 AND kept_notice.subject_key <=> duplicate_notice.subject_key
 AND kept_notice.id < duplicate_notice.id;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = @schema_name
       AND table_name = 'grade_notifications'
       AND index_name = 'idx_grade_notice_dedupe') = 0,
    'CREATE UNIQUE INDEX idx_grade_notice_dedupe ON grade_notifications (exam_id, student_id, recipient_user_id, subject_key)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
