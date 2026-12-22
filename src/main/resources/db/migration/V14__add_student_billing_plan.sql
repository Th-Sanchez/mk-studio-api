ALTER TABLE students
    ADD COLUMN plan_name VARCHAR(120),
    ADD COLUMN monthly_fee_cents INTEGER,
    ADD COLUMN billing_due_day SMALLINT;

ALTER TABLE students
    ADD CONSTRAINT chk_students_monthly_fee_positive CHECK (
        monthly_fee_cents IS NULL OR monthly_fee_cents > 0
    ),
    ADD CONSTRAINT chk_students_billing_due_day_range CHECK (
        billing_due_day IS NULL OR (billing_due_day >= 1 AND billing_due_day <= 28)
    );

CREATE INDEX idx_students_active_billing_plan
    ON students (status)
    WHERE status = 'ACTIVE' AND monthly_fee_cents IS NOT NULL;
