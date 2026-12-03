ALTER TABLE users DROP CONSTRAINT users_status_ck;
ALTER TABLE users ADD CONSTRAINT users_status_ck
    CHECK (status IN ('ACTIVE', 'DISABLED', 'LEFT', 'FROZEN', 'DEACTIVATED', 'TERMINATED'));

CREATE TABLE account_devices (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    user_id UUID NOT NULL,
    device_identifier_hash CHAR(64) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    platform VARCHAR(40) NOT NULL,
    trust_status VARCHAR(20) NOT NULL,
    risk_status VARCHAR(20) NOT NULL,
    first_seen_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_active_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    disabled_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT account_devices_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT account_devices_trust_ck CHECK (trust_status IN ('TRUSTED', 'PENDING', 'DISABLED')),
    CONSTRAINT account_devices_risk_ck CHECK (risk_status IN ('NORMAL', 'NEW_DEVICE', 'DISABLED')),
    CONSTRAINT account_devices_platform_ck CHECK (platform IN ('WEB', 'WINDOWS', 'ANDROID', 'IOS', 'COMPATIBLE')),
    CONSTRAINT account_devices_identity_uk UNIQUE (tenant_id, user_id, device_identifier_hash),
    CONSTRAINT account_devices_tenant_id_uk UNIQUE (tenant_id, id)
);

INSERT INTO account_devices
    (id, tenant_id, user_id, device_identifier_hash, display_name, platform, trust_status, risk_status,
     first_seen_at, last_active_at)
SELECT gen_random_uuid(), u.tenant_id, u.id,
       '9e54799538d8bd3eab8acb32b4dce36f449570dbc3b219056d0c981cce178373',
       '兼容客户端', 'COMPATIBLE', 'TRUSTED', 'NORMAL', u.created_at, CURRENT_TIMESTAMP
FROM users u;

ALTER TABLE auth_sessions ADD COLUMN device_id UUID;
UPDATE auth_sessions s SET device_id = d.id
FROM account_devices d
WHERE d.tenant_id = s.tenant_id AND d.user_id = s.user_id AND d.platform = 'COMPATIBLE';
ALTER TABLE auth_sessions ALTER COLUMN device_id SET NOT NULL;
ALTER TABLE auth_sessions ADD CONSTRAINT auth_sessions_device_fk
    FOREIGN KEY (tenant_id, device_id) REFERENCES account_devices(tenant_id, id);
CREATE INDEX auth_sessions_device_idx ON auth_sessions (device_id, revoked_at);

ALTER TABLE realtime_connection_tickets ADD COLUMN device_id UUID;
ALTER TABLE realtime_connection_tickets ADD CONSTRAINT realtime_tickets_device_fk
    FOREIGN KEY (tenant_id, device_id) REFERENCES account_devices(tenant_id, id);
CREATE INDEX realtime_tickets_device_idx ON realtime_connection_tickets (device_id, consumed_at);

CREATE TABLE device_verification_challenges (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    user_id UUID NOT NULL,
    device_id UUID NOT NULL,
    code_hash CHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    used_at TIMESTAMPTZ,
    delivery_status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT device_challenge_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT device_challenge_device_fk FOREIGN KEY (tenant_id, device_id)
        REFERENCES account_devices(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT device_challenge_attempts_ck CHECK (failed_attempts >= 0 AND max_attempts BETWEEN 1 AND 10),
    CONSTRAINT device_challenge_delivery_ck CHECK (delivery_status IN ('PENDING', 'DELIVERED', 'FAILED'))
);
CREATE INDEX device_challenge_lookup_idx
    ON device_verification_challenges (tenant_id, user_id, device_id, expires_at DESC);

CREATE TABLE account_handoffs (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    departing_user_id UUID NOT NULL,
    recipient_user_id UUID NOT NULL,
    requested_by UUID NOT NULL,
    approved_by UUID,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    approved_at TIMESTAMPTZ,
    CONSTRAINT account_handoffs_departing_fk FOREIGN KEY (tenant_id, departing_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT account_handoffs_recipient_fk FOREIGN KEY (tenant_id, recipient_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT account_handoffs_requester_fk FOREIGN KEY (tenant_id, requested_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT account_handoffs_approver_fk FOREIGN KEY (tenant_id, approved_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT account_handoffs_status_ck CHECK (status IN ('PENDING', 'APPROVED', 'CANCELLED')),
    CONSTRAINT account_handoffs_distinct_users_ck CHECK (departing_user_id <> recipient_user_id)
);
CREATE UNIQUE INDEX account_handoffs_pending_target_uk
    ON account_handoffs (tenant_id, departing_user_id) WHERE status = 'PENDING';
CREATE INDEX account_handoffs_tenant_time_idx ON account_handoffs (tenant_id, requested_at DESC);
