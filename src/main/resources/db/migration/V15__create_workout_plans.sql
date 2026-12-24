CREATE TABLE workout_plans (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    division_label VARCHAR(16) NOT NULL,
    title VARCHAR(120) NOT NULL,
    goal_notes TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    display_order INTEGER NOT NULL DEFAULT 0,
    created_by_user_id UUID,
    created_by_name VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_workout_plans_student_order
    ON workout_plans (student_id, active DESC, display_order ASC, division_label ASC, created_at ASC);

CREATE TABLE workout_exercises (
    id UUID PRIMARY KEY,
    workout_plan_id UUID NOT NULL REFERENCES workout_plans(id) ON DELETE CASCADE,
    exercise_order INTEGER NOT NULL DEFAULT 0,
    name VARCHAR(120) NOT NULL,
    muscle_group VARCHAR(60),
    sets_count INTEGER NOT NULL,
    reps_target VARCHAR(30) NOT NULL,
    target_load_kg NUMERIC(6, 2),
    rest_seconds INTEGER,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_workout_exercises_sets_range CHECK (sets_count BETWEEN 1 AND 30),
    CONSTRAINT chk_workout_exercises_target_load_non_negative CHECK (
        target_load_kg IS NULL OR target_load_kg >= 0
    ),
    CONSTRAINT chk_workout_exercises_rest_range CHECK (
        rest_seconds IS NULL OR (rest_seconds >= 0 AND rest_seconds <= 600)
    )
);

CREATE INDEX idx_workout_exercises_plan_order
    ON workout_exercises (workout_plan_id, exercise_order ASC, created_at ASC);

CREATE TABLE workout_exercise_logs (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    workout_exercise_id UUID NOT NULL REFERENCES workout_exercises(id) ON DELETE CASCADE,
    performed_date DATE NOT NULL,
    sets_completed INTEGER,
    reps_performed VARCHAR(30),
    load_kg NUMERIC(6, 2) NOT NULL,
    notes TEXT,
    recorded_by_user_id UUID,
    recorded_by_name VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_workout_exercise_logs_sets_range CHECK (
        sets_completed IS NULL OR (sets_completed BETWEEN 1 AND 30)
    ),
    CONSTRAINT chk_workout_exercise_logs_load_non_negative CHECK (load_kg >= 0)
);

CREATE INDEX idx_workout_exercise_logs_exercise_date
    ON workout_exercise_logs (workout_exercise_id, performed_date DESC, created_at DESC);

CREATE INDEX idx_workout_exercise_logs_student_date
    ON workout_exercise_logs (student_id, performed_date DESC, created_at DESC);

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
        'WORKOUT_LOAD_LOGGED'
    ));
