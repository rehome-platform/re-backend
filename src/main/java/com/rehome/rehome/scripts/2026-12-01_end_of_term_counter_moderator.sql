ALTER TABLE end_of_term_decisions
    ADD COLUMN IF NOT EXISTS counter_moderator_id uuid NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'fk_end_of_term_decisions_counter_moderator'
    ) THEN
        ALTER TABLE end_of_term_decisions
            ADD CONSTRAINT fk_end_of_term_decisions_counter_moderator
            FOREIGN KEY (counter_moderator_id) REFERENCES accounts(id);
    END IF;
END $$;
