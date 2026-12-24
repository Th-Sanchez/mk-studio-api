CREATE TABLE studio_settings (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    studio_name VARCHAR(120) NOT NULL DEFAULT 'MK Studio Personal Training',
    opening_time TIME NOT NULL DEFAULT '06:00:00',
    closing_time TIME NOT NULL DEFAULT '21:00:00',
    default_session_duration_minutes INTEGER NOT NULL DEFAULT 60
        CHECK (default_session_duration_minutes BETWEEN 15 AND 240),
    operating_days VARCHAR(80) NOT NULL DEFAULT 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY',
    cancellation_notice_hours INTEGER NOT NULL DEFAULT 12
        CHECK (cancellation_notice_hours BETWEEN 0 AND 168),
    reassessment_due_days INTEGER NOT NULL DEFAULT 60
        CHECK (reassessment_due_days BETWEEN 7 AND 365),
    timezone VARCHAR(60) NOT NULL DEFAULT 'America/Sao_Paulo',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO studio_settings (id) VALUES (1) ON CONFLICT (id) DO NOTHING;

CREATE TABLE studio_plan_templates (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    monthly_fee_cents INTEGER NOT NULL CHECK (monthly_fee_cents > 0),
    default_due_day SMALLINT NOT NULL DEFAULT 10 CHECK (default_due_day BETWEEN 1 AND 28),
    weekly_frequency SMALLINT CHECK (weekly_frequency IS NULL OR (weekly_frequency BETWEEN 1 AND 7)),
    description VARCHAR(300),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    display_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_studio_plan_templates_active_order
    ON studio_plan_templates (active, display_order, name);
