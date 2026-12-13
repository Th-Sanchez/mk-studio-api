CREATE TABLE student_training_notes (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    session_date DATE NOT NULL,
    category VARCHAR(30) NOT NULL DEFAULT 'WORKOUT',
    title VARCHAR(120) NOT NULL,
    notes TEXT NOT NULL,
    created_by_user_id UUID,
    created_by_name VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_training_notes_category CHECK (
        category IN ('WORKOUT', 'PROGRESSION', 'PAIN_RESTRICTION', 'GENERAL')
    )
);

CREATE INDEX idx_training_notes_student_date
    ON student_training_notes (student_id, session_date DESC, created_at DESC);

ALTER TABLE audit_logs
    DROP CONSTRAINT chk_audit_logs_action;

ALTER TABLE audit_logs
    ADD CONSTRAINT chk_audit_logs_action CHECK (action IN (
        'STUDENT_VIEWED',
        'STUDENT_PDF_EXPORTED',
        'STUDENT_DATA_EXPORTED',
        'STUDENT_UPDATED',
        'ASSESSMENT_UPDATED',
        'REASSESSMENT_CREATED',
        'STUDENT_STATUS_UPDATED',
        'STUDENT_DELETED',
        'STUDENT_RETENTION_PURGED',
        'TRAINING_NOTE_CREATED',
        'TRAINING_NOTE_UPDATED',
        'TRAINING_NOTE_DELETED'
    ));
