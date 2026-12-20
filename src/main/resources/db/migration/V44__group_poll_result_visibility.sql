ALTER TABLE group_polls
    ADD COLUMN result_visibility VARCHAR(20) NOT NULL DEFAULT 'ALWAYS',
    ADD CONSTRAINT group_polls_result_visibility_ck
        CHECK (result_visibility IN ('ALWAYS', 'AFTER_VOTE', 'AFTER_CLOSE'));
