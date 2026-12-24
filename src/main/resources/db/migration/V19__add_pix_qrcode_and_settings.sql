ALTER TABLE student_payments
    ADD COLUMN pix_txid VARCHAR(64),
    ADD COLUMN pix_copy_paste TEXT,
    ADD COLUMN pix_qr_code_data_url TEXT;

CREATE UNIQUE INDEX idx_student_payments_pix_txid
    ON student_payments (pix_txid)
    WHERE pix_txid IS NOT NULL;

CREATE TABLE studio_pix_settings (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    pix_key VARCHAR(140) NOT NULL,
    pix_key_type VARCHAR(20) NOT NULL,
    recipient_name VARCHAR(80) NOT NULL,
    city VARCHAR(40) NOT NULL,
    instructions VARCHAR(300),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_studio_pix_settings_key_type CHECK (
        pix_key_type IN ('EMAIL', 'CPF', 'CNPJ', 'PHONE', 'RANDOM')
    )
);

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
        'PAYMENT_PIX_ISSUED'
    ));
