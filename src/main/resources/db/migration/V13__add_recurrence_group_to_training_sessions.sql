ALTER TABLE training_sessions
    ADD COLUMN recurrence_group_id UUID;

CREATE INDEX idx_training_sessions_recurrence_group_date
    ON training_sessions (recurrence_group_id, session_date)
    WHERE recurrence_group_id IS NOT NULL;
