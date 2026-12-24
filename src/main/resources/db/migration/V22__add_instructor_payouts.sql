ALTER TABLE users
    ADD COLUMN payout_model VARCHAR(25) NOT NULL DEFAULT 'NONE'
        CHECK (payout_model IN ('NONE', 'FIXED_PER_SESSION', 'PERCENTAGE')),
    ADD COLUMN payout_fixed_cents INTEGER
        CHECK (payout_fixed_cents IS NULL OR payout_fixed_cents >= 0),
    ADD COLUMN payout_percentage NUMERIC(5,2)
        CHECK (payout_percentage IS NULL OR (payout_percentage >= 0 AND payout_percentage <= 100));

CREATE TABLE instructor_payout_closings (
    id UUID PRIMARY KEY,
    instructor_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    instructor_name VARCHAR(120) NOT NULL,
    reference_month VARCHAR(7) NOT NULL,
    payout_model VARCHAR(25) NOT NULL
        CHECK (payout_model IN ('NONE', 'FIXED_PER_SESSION', 'PERCENTAGE')),
    payout_fixed_cents INTEGER,
    payout_percentage NUMERIC(5,2),
    completed_sessions_count INTEGER NOT NULL CHECK (completed_sessions_count >= 0),
    base_revenue_cents BIGINT NOT NULL DEFAULT 0 CHECK (base_revenue_cents >= 0),
    total_payout_cents BIGINT NOT NULL DEFAULT 0 CHECK (total_payout_cents >= 0),
    status VARCHAR(20) NOT NULL DEFAULT 'CLOSED'
        CHECK (status IN ('CLOSED', 'PAID')),
    notes VARCHAR(500),
    closed_by_user_id UUID,
    closed_by_email VARCHAR(160),
    closed_by_name VARCHAR(120),
    closed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    paid_at TIMESTAMPTZ,
    paid_by_name VARCHAR(120),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_instructor_payout_month UNIQUE (instructor_id, reference_month)
);

CREATE INDEX idx_instructor_payout_closings_month
    ON instructor_payout_closings (reference_month, instructor_id);
