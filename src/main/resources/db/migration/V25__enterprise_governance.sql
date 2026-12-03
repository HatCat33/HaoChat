CREATE TABLE governance_role_assignments (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    role_code VARCHAR(40) NOT NULL,
    granted_by UUID,
    reason VARCHAR(500) NOT NULL,
    expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT governance_roles_code_ck CHECK (role_code IN ('PLATFORM_OPERATOR', 'OPERATIONS', 'SECURITY_AUDITOR')),
    CONSTRAINT governance_roles_granter_fk FOREIGN KEY (granted_by) REFERENCES users(id),
    UNIQUE (user_id, role_code)
);

CREATE INDEX governance_roles_active_idx ON governance_role_assignments (user_id, role_code, expires_at);

CREATE TABLE feature_flags (
    id UUID PRIMARY KEY,
    flag_key VARCHAR(100) NOT NULL,
    scope_type VARCHAR(20) NOT NULL,
    tenant_id UUID REFERENCES tenants(id),
    user_id UUID REFERENCES users(id),
    enabled BOOLEAN NOT NULL,
    owner VARCHAR(120) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    effective_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT feature_flags_scope_ck CHECK (
        (scope_type = 'PLATFORM' AND tenant_id IS NULL AND user_id IS NULL)
        OR (scope_type = 'TENANT' AND tenant_id IS NOT NULL AND user_id IS NULL)
        OR (scope_type = 'USER' AND tenant_id IS NOT NULL AND user_id IS NOT NULL)
    ),
    CONSTRAINT feature_flags_dates_ck CHECK (expires_at IS NULL OR expires_at > effective_at)
);

CREATE UNIQUE INDEX feature_flags_scope_uq ON feature_flags
    (flag_key, scope_type, COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid),
     COALESCE(user_id, '00000000-0000-0000-0000-000000000000'::uuid));

CREATE TABLE feature_flag_changes (
    id UUID PRIMARY KEY,
    flag_id UUID NOT NULL REFERENCES feature_flags(id),
    previous_enabled BOOLEAN,
    new_enabled BOOLEAN NOT NULL,
    owner VARCHAR(120) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    effective_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ,
    actor_user_id UUID NOT NULL REFERENCES users(id),
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE risk_alerts (
    id UUID PRIMARY KEY,
    tenant_id UUID REFERENCES tenants(id),
    alert_type VARCHAR(60) NOT NULL,
    severity VARCHAR(20) NOT NULL,
    fingerprint VARCHAR(160) NOT NULL,
    title VARCHAR(200) NOT NULL,
    summary VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    evidence_event_id UUID REFERENCES audit_events(id),
    occurrence_count INTEGER NOT NULL DEFAULT 1,
    first_seen_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_by UUID REFERENCES users(id),
    resolution VARCHAR(1000),
    handled_at TIMESTAMPTZ,
    CONSTRAINT risk_alerts_severity_ck CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT risk_alerts_status_ck CHECK (status IN ('OPEN', 'INVESTIGATING', 'RESOLVED', 'FALSE_POSITIVE')),
    UNIQUE (fingerprint)
);

CREATE INDEX risk_alerts_status_time_idx ON risk_alerts (status, severity, last_seen_at DESC);

CREATE TABLE temporary_tenant_access (
    id UUID PRIMARY KEY,
    operator_user_id UUID NOT NULL REFERENCES users(id),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    incident_number VARCHAR(100) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    metadata_only BOOLEAN NOT NULL DEFAULT TRUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT temporary_access_metadata_ck CHECK (metadata_only = TRUE)
);

CREATE INDEX temporary_tenant_access_active_idx
    ON temporary_tenant_access (operator_user_id, tenant_id, expires_at, revoked_at);
