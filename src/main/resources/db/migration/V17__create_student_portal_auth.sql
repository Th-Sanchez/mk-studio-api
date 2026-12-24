CREATE TABLE student_auth_challenges (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    channel VARCHAR(20) NOT NULL,
    otp_hash VARCHAR(64) NOT NULL,
    magic_token_hash VARCHAR(64) NOT NULL UNIQUE,
    failed_attempts SMALLINT NOT NULL DEFAULT 0,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_student_auth_challenges_channel CHECK (
        channel IN ('WHATSAPP', 'EMAIL')
    ),
    CONSTRAINT chk_student_auth_challenges_attempts CHECK (
        failed_attempts >= 0
    )
);

CREATE INDEX idx_student_auth_challenges_student_active
    ON student_auth_challenges (student_id, created_at DESC)
    WHERE consumed_at IS NULL;

CREATE INDEX idx_student_auth_challenges_expires_at
    ON student_auth_challenges (expires_at);

CREATE TABLE student_refresh_tokens (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    family_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    replaced_by_token_id UUID REFERENCES student_refresh_tokens(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_student_refresh_tokens_student_id
    ON student_refresh_tokens (student_id);

CREATE INDEX idx_student_refresh_tokens_family_id
    ON student_refresh_tokens (family_id);

CREATE INDEX idx_student_refresh_tokens_expires_at
    ON student_refresh_tokens (expires_at);

CREATE INDEX idx_students_email_lower
    ON students (LOWER(email))
    WHERE email IS NOT NULL;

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
        'STUDENT_PORTAL_LOGOUT'
    ));
