ALTER TABLE exam_scores
    ADD COLUMN history_score DECIMAL(6,2) NULL AFTER biology_score,
    ADD COLUMN politics_score DECIMAL(6,2) NULL AFTER history_score,
    ADD COLUMN geography_score DECIMAL(6,2) NULL AFTER politics_score;
