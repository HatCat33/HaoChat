ALTER TABLE invitations
    ADD COLUMN email VARCHAR(200),
    ADD COLUMN phone VARCHAR(40),
    ADD COLUMN max_uses INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN used_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN revoked_at TIMESTAMPTZ,
    ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE invitations ALTER COLUMN username DROP NOT NULL;
ALTER TABLE invitations ALTER COLUMN display_name DROP NOT NULL;
ALTER TABLE invitations ADD CONSTRAINT invitations_usage_ck
    CHECK (max_uses BETWEEN 1 AND 1000 AND used_count BETWEEN 0 AND max_uses);
CREATE INDEX invitations_tenant_status_idx ON invitations (tenant_id, expires_at DESC, created_at DESC);

CREATE UNIQUE INDEX users_tenant_phone_uk ON users (tenant_id, phone) WHERE phone IS NOT NULL;
CREATE UNIQUE INDEX users_tenant_email_uk ON users (tenant_id, lower(email)) WHERE email IS NOT NULL;

CREATE TABLE tenant_login_policies (
    tenant_id UUID PRIMARY KEY REFERENCES tenants(id) ON DELETE CASCADE,
    password_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    email_code_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    phone_code_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    invitation_registration_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    open_registration_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    updated_by UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT tenant_login_policy_method_ck CHECK (
        password_enabled OR email_code_enabled OR phone_code_enabled
    )
);

INSERT INTO tenant_login_policies (tenant_id)
SELECT id FROM tenants;

CREATE TABLE identity_verification_challenges (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    user_id UUID REFERENCES users(id) ON DELETE CASCADE,
    purpose VARCHAR(30) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    destination_hash CHAR(64) NOT NULL,
    destination_hint VARCHAR(200) NOT NULL,
    code_hash CHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    used_at TIMESTAMPTZ,
    delivery_status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT identity_verification_purpose_ck CHECK (purpose IN ('LOGIN', 'INVITATION_ACCEPT')),
    CONSTRAINT identity_verification_channel_ck CHECK (channel IN ('EMAIL', 'PHONE')),
    CONSTRAINT identity_verification_delivery_ck CHECK (delivery_status IN ('PENDING', 'DELIVERED', 'FAILED')),
    CONSTRAINT identity_verification_attempts_ck CHECK (failed_attempts >= 0 AND max_attempts BETWEEN 1 AND 10)
);
CREATE INDEX identity_verification_subject_idx
    ON identity_verification_challenges (tenant_id, user_id, purpose, channel, expires_at DESC);
