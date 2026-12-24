SET @schema_name = DATABASE();

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @schema_name
       AND table_name = 'class_rooms'
       AND column_name = 'grade_code') = 0,
    'ALTER TABLE class_rooms ADD COLUMN grade_code VARCHAR(16) NULL AFTER grade_name',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE class_rooms
SET grade_code = CASE
    WHEN UPPER(TRIM(grade_name)) LIKE '%G1%'
         OR TRIM(grade_name) LIKE '%高一%' THEN 'G1'
    WHEN UPPER(TRIM(grade_name)) LIKE '%G2%'
         OR TRIM(grade_name) LIKE '%高二%' THEN 'G2'
    WHEN UPPER(TRIM(grade_name)) LIKE '%G3%'
         OR TRIM(grade_name) LIKE '%高三%' THEN 'G3'
    ELSE COALESCE(NULLIF(TRIM(grade_code), ''), 'G2')
END
WHERE grade_code IS NULL OR TRIM(grade_code) = '';

ALTER TABLE class_rooms
    MODIFY COLUMN grade_code VARCHAR(16) NOT NULL DEFAULT 'G2';
