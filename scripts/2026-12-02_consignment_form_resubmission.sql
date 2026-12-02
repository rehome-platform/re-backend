ALTER TABLE consignment_forms
    ADD COLUMN IF NOT EXISTS resubmitted_from_form_id uuid,
    ADD COLUMN IF NOT EXISTS rejected_at timestamptz,
    ADD COLUMN IF NOT EXISTS reject_stage varchar(20);

UPDATE consignment_forms
SET rejected_at = updated_at
WHERE status = 'REJECTED'
  AND rejected_at IS NULL;

UPDATE consignment_forms f
SET reject_stage = CASE WHEN EXISTS (
        SELECT 1
        FROM audit_logs a
        WHERE a.target_type = 'CONSIGNMENT_FORM'
          AND a.target_id = f.id::text
          AND a.action_type = 'RETURN_ONSITE'
    ) THEN 'COUNTER' ELSE 'REVIEW' END
WHERE f.status = 'REJECTED'
  AND f.reject_stage IS NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'fk_consignment_forms_resubmitted_from'
          AND conrelid = 'consignment_forms'::regclass
    ) THEN
        ALTER TABLE consignment_forms
            ADD CONSTRAINT fk_consignment_forms_resubmitted_from
            FOREIGN KEY (resubmitted_from_form_id)
            REFERENCES consignment_forms(id)
            ON DELETE SET NULL;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_consignment_forms_resubmitted_from
    ON consignment_forms (resubmitted_from_form_id);
