CREATE TABLE attendance_shifts (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    name VARCHAR(120) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    break_minutes INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_shifts_status_ck CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT attendance_shifts_break_ck CHECK (break_minutes BETWEEN 0 AND 480),
    CONSTRAINT attendance_shifts_creator_fk FOREIGN KEY (tenant_id, created_by) REFERENCES users(tenant_id, id),
    UNIQUE (tenant_id, name)
);

CREATE TABLE attendance_groups (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    name VARCHAR(120) NOT NULL,
    group_type VARCHAR(20) NOT NULL,
    shift_id UUID NOT NULL REFERENCES attendance_shifts(id),
    effective_from DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT attendance_groups_type_ck CHECK (group_type IN ('FIXED')),
    CONSTRAINT attendance_groups_status_ck CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT attendance_groups_creator_fk FOREIGN KEY (tenant_id, created_by) REFERENCES users(tenant_id, id),
    UNIQUE (tenant_id, name, effective_from)
);

CREATE TABLE attendance_group_members (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    group_id UUID NOT NULL REFERENCES attendance_groups(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE,
    assigned_by UUID NOT NULL,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, group_id, user_id, effective_from),
    CONSTRAINT attendance_members_dates_ck CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT attendance_members_user_fk FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT attendance_members_actor_fk FOREIGN KEY (tenant_id, assigned_by) REFERENCES users(tenant_id, id)
);

CREATE INDEX attendance_members_user_date_idx
    ON attendance_group_members (tenant_id, user_id, effective_from, effective_to);
