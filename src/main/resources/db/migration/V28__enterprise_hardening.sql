ALTER TABLE message_retention_runs ALTER COLUMN requested_by DROP NOT NULL;
ALTER TABLE message_retention_runs ADD COLUMN trigger_type VARCHAR(20) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE message_retention_runs ADD COLUMN scheduled_for DATE;
ALTER TABLE message_retention_runs ADD COLUMN failure_code VARCHAR(80);
ALTER TABLE message_retention_runs ADD CONSTRAINT message_retention_trigger_ck
    CHECK (trigger_type IN ('MANUAL', 'SCHEDULED'));
ALTER TABLE message_retention_runs ADD CONSTRAINT message_retention_schedule_ck
    CHECK ((trigger_type = 'MANUAL' AND scheduled_for IS NULL)
        OR (trigger_type = 'SCHEDULED' AND scheduled_for IS NOT NULL));
CREATE UNIQUE INDEX message_retention_scheduled_once_uk
    ON message_retention_runs (tenant_id, scheduled_for)
    WHERE trigger_type = 'SCHEDULED';
CREATE INDEX message_retention_runs_status_idx
    ON message_retention_runs (status, created_at);
