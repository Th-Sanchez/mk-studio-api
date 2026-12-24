CREATE TABLE student_workout_completions (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    workout_plan_id UUID NOT NULL REFERENCES workout_plans(id) ON DELETE CASCADE,
    completed_date DATE NOT NULL,
    completed_exercise_ids TEXT NOT NULL DEFAULT '',
    completed_exercises_count INTEGER NOT NULL,
    total_exercises_count INTEGER NOT NULL,
    notes VARCHAR(500),
    completed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_workout_completion_counts CHECK (
        completed_exercises_count >= 0
        AND total_exercises_count >= 0
        AND completed_exercises_count <= total_exercises_count
    )
);

CREATE INDEX idx_student_workout_completions_student_date
    ON student_workout_completions (student_id, completed_date DESC, completed_at DESC);

CREATE TABLE student_session_requests (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES training_sessions(id) ON DELETE CASCADE,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    request_type VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reason VARCHAR(500) NOT NULL,
    preferred_date DATE,
    preferred_time VARCHAR(40),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_student_session_requests_type CHECK (
        request_type IN ('ABSENCE_NOTICE', 'RESCHEDULE')
    ),
    CONSTRAINT chk_student_session_requests_status CHECK (
        status IN ('PENDING', 'ACKNOWLEDGED', 'APPROVED', 'REJECTED')
    )
);

CREATE INDEX idx_student_session_requests_student_created
    ON student_session_requests (student_id, created_at DESC);

CREATE INDEX idx_student_session_requests_session
    ON student_session_requests (session_id);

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
        'STUDENT_SESSION_CHANGE_REQUESTED'
    ));
