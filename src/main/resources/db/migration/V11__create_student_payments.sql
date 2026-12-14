CREATE TABLE student_payments (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    description VARCHAR(150) NOT NULL,
    reference_month VARCHAR(7) NOT NULL,
    amount_cents INTEGER NOT NULL,
    due_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    payment_method VARCHAR(30),
    paid_at TIMESTAMPTZ,
    notes TEXT,
    created_by_user_id UUID,
    created_by_name VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_student_payments_amount_positive CHECK (amount_cents > 0),
    CONSTRAINT chk_student_payments_status CHECK (
        status IN ('PENDING', 'PAID', 'CANCELED')
    ),
    CONSTRAINT chk_student_payments_method CHECK (
        payment_method IS NULL OR payment_method IN (
            'PIX', 'CASH', 'CREDIT_CARD', 'DEBIT_CARD', 'BANK_TRANSFER', 'OTHER'
        )
    ),
    CONSTRAINT chk_student_payments_ref_month CHECK (
        reference_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'
    )
);

CREATE INDEX idx_student_payments_ref_month_due
    ON student_payments (reference_month, due_date ASC);

CREATE INDEX idx_student_payments_student_due
    ON student_payments (student_id, due_date DESC, created_at DESC);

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
        'PAYMENT_DELETED'
    ));
