CREATE TABLE attendance_calendar_days (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    calendar_date DATE NOT NULL,
    day_type VARCHAR(20) NOT NULL,
    name VARCHAR(120) NOT NULL,
    created_by UUID NOT NULL,
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_calendar_type_ck CHECK (day_type IN ('WORKDAY', 'REST_DAY', 'PUBLIC_HOLIDAY')),
    CONSTRAINT attendance_calendar_creator_fk FOREIGN KEY (tenant_id, created_by) REFERENCES users(tenant_id, id),
    UNIQUE (tenant_id, calendar_date)
);

CREATE INDEX attendance_calendar_date_idx
    ON attendance_calendar_days (tenant_id, calendar_date);
