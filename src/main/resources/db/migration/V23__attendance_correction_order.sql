ALTER TABLE attendance_result_corrections
    ADD COLUMN correction_order BIGSERIAL NOT NULL;

CREATE UNIQUE INDEX attendance_result_corrections_order_uq
    ON attendance_result_corrections (correction_order);

DROP INDEX attendance_result_corrections_lookup_idx;
CREATE INDEX attendance_result_corrections_lookup_idx
    ON attendance_result_corrections (tenant_id, user_id, work_date, correction_order);
