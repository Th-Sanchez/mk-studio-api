CREATE TABLE training_sessions (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    instructor_id UUID REFERENCES users(id) ON DELETE SET NULL,
    instructor_name VARCHAR(120),
    session_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    notes TEXT,
    checked_in_at TIMESTAMPTZ,
    created_by_user_id UUID,
    created_by_name VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_training_sessions_status CHECK (
        status IN ('SCHEDULED', 'COMPLETED', 'MISSED', 'CANCELED')
    ),
    CONSTRAINT chk_training_sessions_time_order CHECK (
        end_time > start_time
    )
);

CREATE INDEX idx_training_sessions_date_time
    ON training_sessions (session_date, start_time);

CREATE INDEX idx_training_sessions_student_date
    ON training_sessions (student_id, session_date DESC, start_time DESC);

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
        'TRAINING_NOTE_DELETED',
        'SESSION_CREATED',
        'SESSION_UPDATED',
        'SESSION_ATTENDANCE_UPDATED',
        'SESSION_DELETED'
    ));
