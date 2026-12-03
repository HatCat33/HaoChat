CREATE TABLE attendance_clock_records (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    user_id UUID NOT NULL,
    group_id UUID NOT NULL REFERENCES attendance_groups(id),
    shift_id UUID NOT NULL REFERENCES attendance_shifts(id),
    work_date DATE NOT NULL,
    clock_type VARCHAR(20) NOT NULL,
    method VARCHAR(20) NOT NULL,
    wifi_identifier VARCHAR(120),
    latitude NUMERIC(9,6),
    longitude NUMERIC(9,6),
    location_label VARCHAR(200),
    note VARCHAR(500) NOT NULL DEFAULT '',
    privacy_acknowledged BOOLEAN NOT NULL DEFAULT FALSE,
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    clocked_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_clock_user_fk FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_clock_type_ck CHECK (clock_type IN ('IN', 'OUT')),
    CONSTRAINT attendance_clock_method_ck CHECK (method IN ('WIFI', 'FIELD')),
    CONSTRAINT attendance_clock_method_data_ck CHECK (
        (method = 'WIFI' AND wifi_identifier IS NOT NULL AND latitude IS NULL AND longitude IS NULL)
        OR (method = 'FIELD' AND wifi_identifier IS NULL AND latitude IS NOT NULL AND longitude IS NOT NULL
            AND privacy_acknowledged = TRUE)),
    CONSTRAINT attendance_clock_lat_ck CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
    CONSTRAINT attendance_clock_lng_ck CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180),
    UNIQUE (tenant_id, user_id, work_date, clock_type)
);

CREATE INDEX attendance_clock_records_user_date_idx
    ON attendance_clock_records (tenant_id, user_id, work_date, clocked_at);
