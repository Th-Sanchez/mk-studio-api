ALTER TABLE student_anamneses
    ADD COLUMN chest_cm NUMERIC(5, 2),
    ADD COLUMN waist_cm NUMERIC(5, 2),
    ADD COLUMN abdomen_cm NUMERIC(5, 2),
    ADD COLUMN hip_cm NUMERIC(5, 2),
    ADD COLUMN right_arm_cm NUMERIC(5, 2),
    ADD COLUMN left_arm_cm NUMERIC(5, 2),
    ADD COLUMN right_thigh_cm NUMERIC(5, 2),
    ADD COLUMN left_thigh_cm NUMERIC(5, 2),
    ADD COLUMN calf_cm NUMERIC(5, 2);

ALTER TABLE student_anamneses
    ADD CONSTRAINT chk_anamneses_chest_cm CHECK (chest_cm IS NULL OR (chest_cm >= 10.0 AND chest_cm <= 250.0)),
    ADD CONSTRAINT chk_anamneses_waist_cm CHECK (waist_cm IS NULL OR (waist_cm >= 10.0 AND waist_cm <= 250.0)),
    ADD CONSTRAINT chk_anamneses_abdomen_cm CHECK (abdomen_cm IS NULL OR (abdomen_cm >= 10.0 AND abdomen_cm <= 250.0)),
    ADD CONSTRAINT chk_anamneses_hip_cm CHECK (hip_cm IS NULL OR (hip_cm >= 10.0 AND hip_cm <= 250.0)),
    ADD CONSTRAINT chk_anamneses_right_arm_cm CHECK (right_arm_cm IS NULL OR (right_arm_cm >= 10.0 AND right_arm_cm <= 250.0)),
    ADD CONSTRAINT chk_anamneses_left_arm_cm CHECK (left_arm_cm IS NULL OR (left_arm_cm >= 10.0 AND left_arm_cm <= 250.0)),
    ADD CONSTRAINT chk_anamneses_right_thigh_cm CHECK (right_thigh_cm IS NULL OR (right_thigh_cm >= 10.0 AND right_thigh_cm <= 250.0)),
    ADD CONSTRAINT chk_anamneses_left_thigh_cm CHECK (left_thigh_cm IS NULL OR (left_thigh_cm >= 10.0 AND left_thigh_cm <= 250.0)),
    ADD CONSTRAINT chk_anamneses_calf_cm CHECK (calf_cm IS NULL OR (calf_cm >= 10.0 AND calf_cm <= 250.0));

CREATE TABLE student_evolution_photos (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    taken_date DATE NOT NULL,
    angle VARCHAR(20) NOT NULL,
    notes VARCHAR(500),
    content_type VARCHAR(50) NOT NULL,
    size_bytes BIGINT NOT NULL,
    storage_key VARCHAR(255) NOT NULL UNIQUE,
    uploaded_by_user_id UUID,
    uploaded_by_name VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_evolution_photos_angle CHECK (
        angle IN ('FRONT', 'SIDE', 'BACK', 'OTHER')
    ),
    CONSTRAINT chk_evolution_photos_content_type CHECK (
        content_type IN ('image/jpeg', 'image/png', 'image/webp')
    ),
    CONSTRAINT chk_evolution_photos_size CHECK (
        size_bytes > 0 AND size_bytes <= 5242880
    )
);

CREATE INDEX idx_evolution_photos_student_date
    ON student_evolution_photos (student_id, taken_date DESC, created_at DESC);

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
        'EVOLUTION_PHOTO_DELETED'
    ));
