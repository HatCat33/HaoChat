CREATE TABLE attendance_result_corrections (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    user_id UUID NOT NULL,
    work_date DATE NOT NULL,
    previous_status_code VARCHAR(40) NOT NULL,
    corrected_status_code VARCHAR(40) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_by UUID NOT NULL,
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_result_corrections_user_fk
        FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_result_corrections_creator_fk
        FOREIGN KEY (tenant_id, created_by) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_result_corrections_device_fk
        FOREIGN KEY (tenant_id, device_id) REFERENCES account_devices(tenant_id, id),
    CONSTRAINT attendance_result_corrections_session_fk
        FOREIGN KEY (session_id) REFERENCES auth_sessions(id),
    CONSTRAINT attendance_result_corrections_status_ck CHECK (
        corrected_status_code IN ('NORMAL', 'LATE', 'EARLY', 'LATE_EARLY',
            'MISSING_IN', 'MISSING_OUT', 'MISSING_BOTH', 'INSUFFICIENT_MINUTES',
            'LATE_INSUFFICIENT'))
);

CREATE INDEX attendance_result_corrections_lookup_idx
    ON attendance_result_corrections (tenant_id, user_id, work_date, created_at DESC, id DESC);
