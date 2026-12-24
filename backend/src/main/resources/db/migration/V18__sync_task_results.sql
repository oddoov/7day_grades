ALTER TABLE operation_logs ADD COLUMN result_json MEDIUMTEXT NULL;
CREATE INDEX idx_operation_log_user_feature ON operation_logs (operator_user_id, feature, id);
