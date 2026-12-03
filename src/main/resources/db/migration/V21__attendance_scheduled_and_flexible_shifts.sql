ALTER TABLE attendance_shifts
    ADD COLUMN shift_type VARCHAR(20) NOT NULL DEFAULT 'FIXED',
    ADD COLUMN latest_start_time TIME,
    ADD COLUMN required_minutes INTEGER;

ALTER TABLE attendance_shifts ALTER COLUMN end_time DROP NOT NULL;
ALTER TABLE attendance_shifts ADD CONSTRAINT attendance_shifts_type_ck
    CHECK (shift_type IN ('FIXED', 'FLEXIBLE'));
ALTER TABLE attendance_shifts ADD CONSTRAINT attendance_shifts_definition_ck CHECK (
    (shift_type = 'FIXED' AND end_time IS NOT NULL AND end_time <> start_time
        AND latest_start_time IS NULL AND required_minutes IS NULL)
    OR
    (shift_type = 'FLEXIBLE' AND end_time IS NULL AND latest_start_time IS NOT NULL
        AND latest_start_time >= start_time AND required_minutes BETWEEN 1 AND 1440)
);

ALTER TABLE attendance_groups DROP CONSTRAINT attendance_groups_type_ck;
ALTER TABLE attendance_groups ALTER COLUMN shift_id DROP NOT NULL;
ALTER TABLE attendance_groups ADD CONSTRAINT attendance_groups_type_ck
    CHECK (group_type IN ('FIXED', 'SCHEDULED', 'FLEXIBLE'));
ALTER TABLE attendance_groups ADD CONSTRAINT attendance_groups_shift_ck CHECK (
    (group_type IN ('FIXED', 'FLEXIBLE') AND shift_id IS NOT NULL)
    OR (group_type = 'SCHEDULED' AND shift_id IS NULL)
);

CREATE TABLE attendance_group_schedules (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    group_id UUID NOT NULL REFERENCES attendance_groups(id),
    work_date DATE NOT NULL,
    shift_id UUID NOT NULL REFERENCES attendance_shifts(id),
    created_by UUID NOT NULL,
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_schedules_creator_fk FOREIGN KEY (tenant_id, created_by) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_schedules_device_fk FOREIGN KEY (tenant_id, device_id) REFERENCES account_devices(tenant_id, id),
    CONSTRAINT attendance_schedules_session_fk FOREIGN KEY (session_id) REFERENCES auth_sessions(id),
    UNIQUE (tenant_id, group_id, work_date)
);

CREATE INDEX attendance_schedules_group_date_idx
    ON attendance_group_schedules (tenant_id, group_id, work_date);
