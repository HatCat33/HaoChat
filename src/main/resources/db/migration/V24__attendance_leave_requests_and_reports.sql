ALTER TABLE approval_definitions ADD COLUMN template_code VARCHAR(40);
CREATE INDEX approval_definitions_template_idx
    ON approval_definitions (tenant_id, template_code, status);

ALTER TABLE attendance_result_corrections ADD COLUMN source_approval_instance_id UUID;
ALTER TABLE attendance_result_corrections ADD CONSTRAINT attendance_corrections_approval_fk
    FOREIGN KEY (source_approval_instance_id) REFERENCES approval_instances(id);
CREATE UNIQUE INDEX attendance_corrections_approval_uq
    ON attendance_result_corrections (tenant_id, source_approval_instance_id)
    WHERE source_approval_instance_id IS NOT NULL;

INSERT INTO organization_permissions (code, name) VALUES
    ('attendance.report.read', '查看部门考勤报表'),
    ('attendance.report.export', '导出部门考勤报表')
ON CONFLICT (code) DO NOTHING;

CREATE TABLE attendance_leave_types (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    code VARCHAR(40) NOT NULL,
    name VARCHAR(120) NOT NULL,
    annual_allowance_minutes INTEGER NOT NULL DEFAULT 0,
    allow_overdraft BOOLEAN NOT NULL DEFAULT FALSE,
    minimum_unit_minutes INTEGER NOT NULL DEFAULT 60,
    proof_required BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_leave_types_status_ck CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT attendance_leave_types_allowance_ck CHECK (annual_allowance_minutes BETWEEN 0 AND 1000000),
    CONSTRAINT attendance_leave_types_unit_ck CHECK (minimum_unit_minutes BETWEEN 1 AND 1440),
    CONSTRAINT attendance_leave_types_creator_fk FOREIGN KEY (tenant_id, created_by) REFERENCES users(tenant_id, id),
    UNIQUE (tenant_id, code)
);

CREATE TABLE attendance_leave_balances (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    user_id UUID NOT NULL,
    leave_type_id UUID NOT NULL REFERENCES attendance_leave_types(id),
    balance_year INTEGER NOT NULL,
    allocated_minutes INTEGER NOT NULL DEFAULT 0,
    used_minutes INTEGER NOT NULL DEFAULT 0,
    version INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_leave_balances_user_fk FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_leave_balances_values_ck CHECK (allocated_minutes BETWEEN 0 AND 1000000 AND used_minutes BETWEEN -1000000 AND 1000000),
    UNIQUE (tenant_id, user_id, leave_type_id, balance_year)
);

CREATE TABLE attendance_leave_requests (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    user_id UUID NOT NULL,
    leave_type_id UUID NOT NULL REFERENCES attendance_leave_types(id),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    duration_unit VARCHAR(20) NOT NULL,
    requested_minutes INTEGER NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    approval_definition_id UUID NOT NULL REFERENCES approval_definitions(id),
    approval_instance_id UUID UNIQUE REFERENCES approval_instances(id),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    applied_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    decided_at TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    CONSTRAINT attendance_leave_requests_user_fk FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_leave_requests_dates_ck CHECK (end_date >= start_date),
    CONSTRAINT attendance_leave_requests_unit_ck CHECK (duration_unit IN ('DAY', 'HALF_DAY', 'HOUR')),
    CONSTRAINT attendance_leave_requests_minutes_ck CHECK (requested_minutes > 0),
    CONSTRAINT attendance_leave_requests_status_ck CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN', 'CANCELLED')),
    CONSTRAINT attendance_leave_requests_device_fk FOREIGN KEY (tenant_id, device_id) REFERENCES account_devices(tenant_id, id),
    CONSTRAINT attendance_leave_requests_session_fk FOREIGN KEY (session_id) REFERENCES auth_sessions(id)
);

CREATE INDEX attendance_leave_requests_user_date_idx
    ON attendance_leave_requests (tenant_id, user_id, start_date, end_date, status);

CREATE TABLE attendance_leave_balance_entries (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    balance_id UUID NOT NULL REFERENCES attendance_leave_balances(id),
    leave_request_id UUID REFERENCES attendance_leave_requests(id),
    entry_type VARCHAR(30) NOT NULL,
    delta_minutes INTEGER NOT NULL,
    before_used_minutes INTEGER NOT NULL,
    after_used_minutes INTEGER NOT NULL,
    reason VARCHAR(500) NOT NULL,
    actor_user_id UUID NOT NULL,
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_leave_entries_type_ck CHECK (entry_type IN ('INITIALIZE', 'ADJUST', 'DEBIT', 'RESTORE')),
    CONSTRAINT attendance_leave_entries_actor_fk FOREIGN KEY (tenant_id, actor_user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_leave_entries_device_fk FOREIGN KEY (tenant_id, device_id) REFERENCES account_devices(tenant_id, id),
    CONSTRAINT attendance_leave_entries_session_fk FOREIGN KEY (session_id) REFERENCES auth_sessions(id)
);

CREATE UNIQUE INDEX attendance_leave_entries_debit_uq
    ON attendance_leave_balance_entries (tenant_id, leave_request_id, entry_type)
    WHERE leave_request_id IS NOT NULL AND entry_type IN ('DEBIT', 'RESTORE');

CREATE TABLE attendance_correction_requests (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    user_id UUID NOT NULL,
    work_date DATE NOT NULL,
    request_type VARCHAR(20) NOT NULL,
    original_status_code VARCHAR(40) NOT NULL,
    requested_status_code VARCHAR(40) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    approval_definition_id UUID NOT NULL REFERENCES approval_definitions(id),
    approval_instance_id UUID UNIQUE REFERENCES approval_instances(id),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    applied_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    decided_at TIMESTAMPTZ,
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    CONSTRAINT attendance_correction_requests_user_fk FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_correction_requests_type_ck CHECK (request_type IN ('CLOCK_CORRECTION', 'APPEAL')),
    CONSTRAINT attendance_correction_requests_status_ck CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    CONSTRAINT attendance_correction_requests_device_fk FOREIGN KEY (tenant_id, device_id) REFERENCES account_devices(tenant_id, id),
    CONSTRAINT attendance_correction_requests_session_fk FOREIGN KEY (session_id) REFERENCES auth_sessions(id)
);

CREATE UNIQUE INDEX attendance_correction_requests_pending_uq
    ON attendance_correction_requests (tenant_id, user_id, work_date)
    WHERE status = 'PENDING';
CREATE INDEX attendance_correction_requests_user_month_idx
    ON attendance_correction_requests (tenant_id, user_id, work_date, status);

CREATE TABLE attendance_request_policies (
    tenant_id UUID PRIMARY KEY REFERENCES tenants(id),
    correction_window_days INTEGER NOT NULL DEFAULT 30,
    monthly_correction_limit INTEGER NOT NULL DEFAULT 3,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_request_policy_window_ck CHECK (correction_window_days BETWEEN 1 AND 180),
    CONSTRAINT attendance_request_policy_limit_ck CHECK (monthly_correction_limit BETWEEN 0 AND 100),
    CONSTRAINT attendance_request_policy_actor_fk FOREIGN KEY (tenant_id, updated_by) REFERENCES users(tenant_id, id)
);

CREATE TABLE attendance_report_exports (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    actor_user_id UUID NOT NULL,
    scope_type VARCHAR(20) NOT NULL,
    scope_id UUID,
    date_from DATE NOT NULL,
    date_to DATE NOT NULL,
    format VARCHAR(10) NOT NULL,
    row_count INTEGER NOT NULL,
    file_name VARCHAR(200) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_report_exports_scope_ck CHECK (scope_type IN ('PERSONAL', 'DEPARTMENT', 'ENTERPRISE')),
    CONSTRAINT attendance_report_exports_format_ck CHECK (format IN ('XLSX', 'CSV')),
    CONSTRAINT attendance_report_exports_actor_fk FOREIGN KEY (tenant_id, actor_user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_report_exports_device_fk FOREIGN KEY (tenant_id, device_id) REFERENCES account_devices(tenant_id, id),
    CONSTRAINT attendance_report_exports_session_fk FOREIGN KEY (session_id) REFERENCES auth_sessions(id)
);

CREATE INDEX attendance_report_exports_tenant_time_idx
    ON attendance_report_exports (tenant_id, created_at DESC);
