ALTER TABLE users
    ADD COLUMN identity_type VARCHAR(20) NOT NULL DEFAULT 'HUMAN',
    ADD CONSTRAINT users_identity_type_ck CHECK (identity_type IN ('HUMAN', 'BOT'));

CREATE OR REPLACE VIEW identity_user_projection AS
SELECT id, tenant_id, username, display_name, status, role, employee_no, phone, email,
       manager_user_id, created_at, updated_at, member_type, external_organization, identity_type
FROM users;

COMMENT ON VIEW identity_user_projection IS
    'Identity-owned stable read contract including member classification and human-visible BOT identity type.';

CREATE TABLE open_platform_applications (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    owner_user_id UUID NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    scopes JSONB NOT NULL DEFAULT '[]'::jsonb,
    ip_allowlist JSONB NOT NULL DEFAULT '[]'::jsonb,
    app_rate_limit_per_minute INTEGER NOT NULL DEFAULT 120,
    tenant_rate_limit_per_minute INTEGER NOT NULL DEFAULT 1200,
    last_used_at TIMESTAMPTZ,
    last_used_ip VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT open_platform_apps_status_ck CHECK (status IN ('ACTIVE', 'SUSPENDED', 'REVOKED')),
    CONSTRAINT open_platform_apps_name_ck CHECK (char_length(trim(display_name)) BETWEEN 1 AND 120),
    CONSTRAINT open_platform_apps_rate_ck CHECK (
        app_rate_limit_per_minute BETWEEN 1 AND 10000
        AND tenant_rate_limit_per_minute BETWEEN 1 AND 100000
        AND app_rate_limit_per_minute <= tenant_rate_limit_per_minute
    ),
    CONSTRAINT open_platform_apps_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT open_platform_apps_owner_fk FOREIGN KEY (tenant_id, owner_user_id)
        REFERENCES users(tenant_id, id)
);

CREATE INDEX open_platform_apps_tenant_status_idx
    ON open_platform_applications (tenant_id, status, created_at DESC);

CREATE TABLE open_platform_credentials (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    application_id UUID NOT NULL,
    secret_hash VARCHAR(255) NOT NULL,
    secret_prefix VARCHAR(16) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    expires_at TIMESTAMPTZ,
    last_used_at TIMESTAMPTZ,
    last_used_ip VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT open_platform_credentials_status_ck CHECK (status IN ('ACTIVE', 'REVOKED')),
    CONSTRAINT open_platform_credentials_app_fk FOREIGN KEY (tenant_id, application_id)
        REFERENCES open_platform_applications(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT open_platform_credentials_tenant_id_id_uk UNIQUE (tenant_id, id)
);

CREATE INDEX open_platform_credentials_active_idx
    ON open_platform_credentials (application_id, status, expires_at);

CREATE TABLE open_platform_access_tokens (
    token_hash CHAR(64) PRIMARY KEY,
    tenant_id UUID NOT NULL,
    application_id UUID NOT NULL,
    credential_id UUID NOT NULL,
    scopes JSONB NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_used_at TIMESTAMPTZ,
    last_used_ip VARCHAR(64),
    CONSTRAINT open_platform_tokens_app_fk FOREIGN KEY (tenant_id, application_id)
        REFERENCES open_platform_applications(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT open_platform_tokens_credential_fk FOREIGN KEY (tenant_id, credential_id)
        REFERENCES open_platform_credentials(tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX open_platform_tokens_expiry_idx
    ON open_platform_access_tokens (expires_at) WHERE revoked_at IS NULL;

CREATE TABLE open_platform_webhook_subscriptions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    application_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    event_version VARCHAR(20) NOT NULL DEFAULT 'v1',
    endpoint_url VARCHAR(2048) NOT NULL,
    signing_secret_hash VARCHAR(255) NOT NULL,
    signing_secret_version INTEGER NOT NULL DEFAULT 1,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    max_attempts INTEGER NOT NULL DEFAULT 5,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT open_platform_webhook_sub_status_ck CHECK (status IN ('ACTIVE', 'SUSPENDED', 'REVOKED')),
    CONSTRAINT open_platform_webhook_sub_attempts_ck CHECK (max_attempts BETWEEN 1 AND 10),
    CONSTRAINT open_platform_webhook_sub_app_fk FOREIGN KEY (tenant_id, application_id)
        REFERENCES open_platform_applications(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT open_platform_webhook_sub_creator_fk FOREIGN KEY (tenant_id, created_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT open_platform_webhook_sub_uk UNIQUE (application_id, event_type, endpoint_url),
    CONSTRAINT open_platform_webhook_sub_tenant_id_id_uk UNIQUE (tenant_id, id)
);

CREATE TABLE open_platform_webhook_deliveries (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    application_id UUID NOT NULL,
    subscription_id UUID NOT NULL,
    event_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    event_version VARCHAR(20) NOT NULL,
    envelope JSONB NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_failure_code VARCHAR(80),
    replay_of UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    CONSTRAINT open_platform_webhook_delivery_status_ck
        CHECK (status IN ('PENDING', 'DELIVERING', 'DELIVERED', 'DEAD_LETTER')),
    CONSTRAINT open_platform_webhook_delivery_sub_fk FOREIGN KEY (tenant_id, subscription_id)
        REFERENCES open_platform_webhook_subscriptions(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT open_platform_webhook_delivery_app_fk FOREIGN KEY (tenant_id, application_id)
        REFERENCES open_platform_applications(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT open_platform_webhook_delivery_replay_fk FOREIGN KEY (replay_of)
        REFERENCES open_platform_webhook_deliveries(id),
    CONSTRAINT open_platform_webhook_delivery_event_uk UNIQUE (subscription_id, event_id),
    CONSTRAINT open_platform_webhook_delivery_key_uk UNIQUE (subscription_id, idempotency_key),
    CONSTRAINT open_platform_webhook_delivery_tenant_id_id_uk UNIQUE (tenant_id, id)
);

CREATE INDEX open_platform_webhook_delivery_due_idx
    ON open_platform_webhook_deliveries (status, next_attempt_at);

CREATE TABLE open_platform_webhook_attempts (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    delivery_id UUID NOT NULL,
    attempt_no INTEGER NOT NULL,
    attempted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    http_status INTEGER,
    failure_code VARCHAR(80),
    duration_ms BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT open_platform_webhook_attempt_delivery_fk FOREIGN KEY (tenant_id, delivery_id)
        REFERENCES open_platform_webhook_deliveries(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT open_platform_webhook_attempt_no_uk UNIQUE (delivery_id, attempt_no)
);

CREATE TABLE open_platform_bot_identities (
    application_id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    bot_user_id UUID NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT open_platform_bot_status_ck CHECK (status IN ('ACTIVE', 'REVOKED')),
    CONSTRAINT open_platform_bot_app_fk FOREIGN KEY (tenant_id, application_id)
        REFERENCES open_platform_applications(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT open_platform_bot_user_fk FOREIGN KEY (tenant_id, bot_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT open_platform_bot_creator_fk FOREIGN KEY (tenant_id, created_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT open_platform_bot_user_uk UNIQUE (tenant_id, bot_user_id)
);

CREATE TABLE open_platform_bot_installations (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    application_id UUID NOT NULL,
    bot_user_id UUID NOT NULL,
    target_type VARCHAR(20) NOT NULL,
    target_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    installed_by UUID NOT NULL,
    installed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    removed_at TIMESTAMPTZ,
    CONSTRAINT open_platform_bot_install_target_ck CHECK (target_type IN ('DIRECT', 'GROUP')),
    CONSTRAINT open_platform_bot_install_status_ck CHECK (status IN ('ACTIVE', 'REMOVED')),
    CONSTRAINT open_platform_bot_install_app_fk FOREIGN KEY (tenant_id, application_id)
        REFERENCES open_platform_applications(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT open_platform_bot_install_user_fk FOREIGN KEY (tenant_id, bot_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT open_platform_bot_install_installer_fk FOREIGN KEY (tenant_id, installed_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT open_platform_bot_install_uk UNIQUE (application_id, target_type, target_id),
    CONSTRAINT open_platform_bot_install_tenant_id_id_uk UNIQUE (tenant_id, id)
);

CREATE TABLE open_platform_bot_requests (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    application_id UUID NOT NULL,
    target_type VARCHAR(20) NOT NULL,
    target_id UUID NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    client_message_id UUID NOT NULL,
    message_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT open_platform_bot_request_target_ck CHECK (target_type IN ('DIRECT', 'GROUP')),
    CONSTRAINT open_platform_bot_request_app_fk FOREIGN KEY (tenant_id, application_id)
        REFERENCES open_platform_applications(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT open_platform_bot_request_uk
        UNIQUE (application_id, target_type, target_id, idempotency_key)
);

CREATE TABLE open_platform_audit_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    actor_kind VARCHAR(20) NOT NULL,
    actor_id UUID NOT NULL,
    application_id UUID,
    event_type VARCHAR(100) NOT NULL,
    target_type VARCHAR(80),
    target_id VARCHAR(160),
    request_id VARCHAR(128),
    source_ip VARCHAR(64),
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT open_platform_audit_actor_ck CHECK (actor_kind IN ('HUMAN', 'APPLICATION', 'SYSTEM'))
);

CREATE INDEX open_platform_audit_tenant_time_idx
    ON open_platform_audit_events (tenant_id, created_at DESC);
