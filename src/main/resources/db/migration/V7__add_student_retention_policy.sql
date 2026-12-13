ALTER TABLE students
    ADD COLUMN inactivated_at TIMESTAMPTZ;

UPDATE students
SET inactivated_at = updated_at
WHERE status = 'INACTIVE'
  AND inactivated_at IS NULL;

CREATE INDEX idx_students_inactive_retention
    ON students (inactivated_at)
    WHERE status = 'INACTIVE' AND inactivated_at IS NOT NULL;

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
        'STUDENT_RETENTION_PURGED'
    ));
