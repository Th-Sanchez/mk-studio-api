CREATE TABLE student_session_packages (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    total_credits INTEGER NOT NULL CHECK (total_credits > 0),
    remaining_credits INTEGER NOT NULL CHECK (remaining_credits >= 0 AND remaining_credits <= total_credits),
    price_cents INTEGER CHECK (price_cents IS NULL OR price_cents > 0),
    expires_at DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'EXHAUSTED', 'EXPIRED', 'CANCELED')),
    notes VARCHAR(500),
    created_by_user_id UUID,
    created_by_name VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_student_session_packages_student_status
    ON student_session_packages (student_id, status, expires_at, created_at);

CREATE TABLE session_credit_transactions (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    package_id UUID REFERENCES student_session_packages(id) ON DELETE SET NULL,
    session_id UUID REFERENCES training_sessions(id) ON DELETE SET NULL,
    bucket VARCHAR(20) NOT NULL CHECK (bucket IN ('PACKAGE', 'MAKEUP')),
    transaction_type VARCHAR(30) NOT NULL CHECK (transaction_type IN (
        'PACKAGE_PURCHASE',
        'PACKAGE_CANCELED',
        'SESSION_CONSUMED',
        'SESSION_REFUND',
        'MAKEUP_GRANTED',
        'MAKEUP_REVERSED',
        'MANUAL_CREDIT',
        'MANUAL_DEBIT'
    )),
    delta INTEGER NOT NULL CHECK (delta <> 0),
    balance_after INTEGER NOT NULL CHECK (balance_after >= 0),
    reason VARCHAR(300),
    created_by_user_id UUID,
    created_by_name VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_session_credit_tx_student_created
    ON session_credit_transactions (student_id, created_at DESC);

CREATE INDEX idx_session_credit_tx_session
    ON session_credit_transactions (session_id)
    WHERE session_id IS NOT NULL;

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
        'COMMUNICATIONS_OPT_IN_UPDATED',
        'SESSION_PACKAGE_CREATED',
        'SESSION_PACKAGE_CANCELED',
        'SESSION_CREDIT_CONSUMED',
        'SESSION_CREDIT_REFUNDED',
        'SESSION_MAKEUP_GRANTED',
        'SESSION_CREDIT_ADJUSTED'
    ));
