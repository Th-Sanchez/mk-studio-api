ALTER TABLE students
    ADD COLUMN communications_opt_in BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN communications_opt_in_updated_at TIMESTAMPTZ;

CREATE TABLE reminder_dispatches (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    reminder_type VARCHAR(30) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    recipient VARCHAR(160) NOT NULL,
    reference_date DATE NOT NULL,
    reference_entity_id UUID,
    idempotency_key VARCHAR(160) NOT NULL UNIQUE,
    status VARCHAR(25) NOT NULL,
    message_preview VARCHAR(500),
    error_message VARCHAR(500),
    dispatched_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_reminder_dispatches_type CHECK (
        reminder_type IN ('SESSION_D1', 'PAYMENT_DUE_D2', 'PAYMENT_OVERDUE_D3', 'CHURN_RISK_ALERT')
    ),
    CONSTRAINT chk_reminder_dispatches_channel CHECK (
        channel IN ('WHATSAPP', 'EMAIL', 'INTERNAL')
    ),
    CONSTRAINT chk_reminder_dispatches_status CHECK (
        status IN ('SENT', 'SKIPPED_OPT_OUT', 'FAILED')
    )
);

CREATE INDEX idx_reminder_dispatches_dispatched_at
    ON reminder_dispatches (dispatched_at DESC);

CREATE INDEX idx_reminder_dispatches_type_status
    ON reminder_dispatches (reminder_type, status, dispatched_at DESC);

CREATE INDEX idx_reminder_dispatches_student
    ON reminder_dispatches (student_id, dispatched_at DESC);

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
        'SESSION_DELETED',
        'PAYMENT_CREATED',
        'PAYMENT_UPDATED',
        'PAYMENT_MARKED_PAID',
        'PAYMENT_CANCELED',
        'PAYMENT_DELETED',
        'WORKOUT_PLAN_CREATED',
        'WORKOUT_PLAN_UPDATED',
        'WORKOUT_PLAN_DELETED',
        'WORKOUT_LOAD_LOGGED',
        'EVOLUTION_PHOTO_UPLOADED',
        'EVOLUTION_PHOTO_VIEWED',
        'EVOLUTION_PHOTO_DELETED',
        'STUDENT_PORTAL_OTP_REQUESTED',
        'STUDENT_PORTAL_LOGIN_SUCCEEDED',
        'STUDENT_PORTAL_LOGIN_FAILED',
        'STUDENT_PORTAL_LOGOUT',
        'STUDENT_WORKOUT_COMPLETED',
        'STUDENT_SESSION_CHANGE_REQUESTED',
        'PAYMENT_PIX_ISSUED',
        'COMMUNICATIONS_OPT_IN_UPDATED'
    ));
