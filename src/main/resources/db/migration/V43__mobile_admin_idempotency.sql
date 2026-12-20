CREATE TABLE identity_lifecycle_commands (
    tenant_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    target_user_id UUID NOT NULL,
    request_hash CHAR(64) NOT NULL,
    action VARCHAR(30) NOT NULL,
    resulting_status VARCHAR(30),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    PRIMARY KEY (tenant_id, actor_user_id, idempotency_key),
    CONSTRAINT identity_lifecycle_commands_actor_fk FOREIGN KEY (tenant_id, actor_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT identity_lifecycle_commands_target_fk FOREIGN KEY (tenant_id, target_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT identity_lifecycle_commands_key_ck CHECK (length(trim(idempotency_key)) > 0)
);

CREATE INDEX identity_lifecycle_commands_created_idx
    ON identity_lifecycle_commands (tenant_id, created_at DESC);

CREATE TABLE rtc_tenant_policy_commands (
    tenant_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    PRIMARY KEY (tenant_id, actor_user_id, idempotency_key),
    CONSTRAINT rtc_tenant_policy_commands_actor_fk FOREIGN KEY (tenant_id, actor_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_tenant_policy_commands_key_ck CHECK (length(trim(idempotency_key)) > 0)
);

CREATE INDEX rtc_tenant_policy_commands_created_idx
    ON rtc_tenant_policy_commands (tenant_id, created_at DESC);

CREATE TABLE governance_alert_commands (
    tenant_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    alert_id UUID NOT NULL,
    request_hash CHAR(64) NOT NULL,
    resulting_status VARCHAR(30),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    PRIMARY KEY (tenant_id, actor_user_id, idempotency_key),
    CONSTRAINT governance_alert_commands_actor_fk FOREIGN KEY (tenant_id, actor_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT governance_alert_commands_key_ck CHECK (length(trim(idempotency_key)) > 0)
);

CREATE INDEX governance_alert_commands_created_idx
    ON governance_alert_commands (tenant_id, created_at DESC);
