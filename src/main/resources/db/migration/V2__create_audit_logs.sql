CREATE TABLE audit_logs (
    id UUID PRIMARY KEY,
    action VARCHAR(40) NOT NULL,
    student_id UUID NOT NULL,
    anamnesis_id UUID,

    actor_user_id UUID,
    actor_email VARCHAR(160),
    actor_name VARCHAR(120),
    actor_ip VARCHAR(64),
    actor_user_agent VARCHAR(300),

    details TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_audit_logs_action CHECK (action IN (
        'STUDENT_VIEWED',
        'STUDENT_PDF_EXPORTED',
        'STUDENT_UPDATED',
        'ASSESSMENT_UPDATED',
        'STUDENT_STATUS_UPDATED',
        'STUDENT_DELETED'
    ))
);

CREATE INDEX idx_audit_logs_created_at ON audit_logs (created_at DESC);
CREATE INDEX idx_audit_logs_student_created ON audit_logs (student_id, created_at DESC);
CREATE INDEX idx_audit_logs_action_created ON audit_logs (action, created_at DESC);
