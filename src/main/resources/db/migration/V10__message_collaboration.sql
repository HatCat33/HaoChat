ALTER TABLE direct_messages
    ADD COLUMN reply_to_message_id UUID,
    ADD COLUMN edited_at TIMESTAMPTZ,
    ADD COLUMN recalled_at TIMESTAMPTZ,
    ADD COLUMN important BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT direct_messages_reply_fk FOREIGN KEY (reply_to_message_id) REFERENCES direct_messages(id);

ALTER TABLE group_messages
    ADD COLUMN reply_to_message_id UUID,
    ADD COLUMN edited_at TIMESTAMPTZ,
    ADD COLUMN recalled_at TIMESTAMPTZ,
    ADD COLUMN important BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT group_messages_reply_fk FOREIGN KEY (reply_to_message_id) REFERENCES group_messages(id);

ALTER TABLE in_app_notifications
    ADD COLUMN body_preview VARCHAR(120);

CREATE TABLE message_edit_history (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    conversation_type VARCHAR(20) NOT NULL,
    conversation_id UUID NOT NULL,
    message_id UUID NOT NULL,
    editor_user_id UUID NOT NULL,
    previous_content TEXT NOT NULL,
    edited_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT message_edit_history_type_ck CHECK (conversation_type IN ('DIRECT', 'GROUP')),
    CONSTRAINT message_edit_history_editor_fk FOREIGN KEY (tenant_id, editor_user_id)
        REFERENCES users(tenant_id, id)
);

CREATE INDEX message_edit_history_message_idx
    ON message_edit_history (tenant_id, conversation_type, message_id, edited_at);

CREATE TABLE message_favorites (
    tenant_id UUID NOT NULL,
    user_id UUID NOT NULL,
    conversation_type VARCHAR(20) NOT NULL,
    conversation_id UUID NOT NULL,
    message_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, user_id, conversation_type, message_id),
    CONSTRAINT message_favorites_type_ck CHECK (conversation_type IN ('DIRECT', 'GROUP')),
    CONSTRAINT message_favorites_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX message_favorites_user_idx
    ON message_favorites (tenant_id, user_id, created_at DESC);

CREATE TABLE important_message_confirmations (
    tenant_id UUID NOT NULL,
    conversation_type VARCHAR(20) NOT NULL,
    conversation_id UUID NOT NULL,
    message_id UUID NOT NULL,
    user_id UUID NOT NULL,
    confirmed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, conversation_type, message_id, user_id),
    CONSTRAINT important_confirmations_type_ck CHECK (conversation_type IN ('DIRECT', 'GROUP')),
    CONSTRAINT important_confirmations_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE tenant_message_policies (
    tenant_id UUID PRIMARY KEY REFERENCES tenants(id) ON DELETE CASCADE,
    recall_minutes INTEGER NOT NULL DEFAULT 5,
    edit_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    edit_minutes INTEGER NOT NULL DEFAULT 15,
    retention_days INTEGER NOT NULL DEFAULT 365,
    notification_preview_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT tenant_message_policy_ranges_ck CHECK (
        recall_minutes BETWEEN 1 AND 1440 AND edit_minutes BETWEEN 1 AND 1440
        AND retention_days BETWEEN 30 AND 3650),
    CONSTRAINT tenant_message_policy_user_fk FOREIGN KEY (tenant_id, updated_by)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE message_retention_runs (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    requested_by UUID NOT NULL,
    cutoff_at TIMESTAMPTZ NOT NULL,
    direct_messages_redacted INTEGER NOT NULL DEFAULT 0,
    group_messages_redacted INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    CONSTRAINT message_retention_run_status_ck CHECK (status IN ('RUNNING', 'COMPLETED', 'FAILED')),
    CONSTRAINT message_retention_run_user_fk FOREIGN KEY (tenant_id, requested_by)
        REFERENCES users(tenant_id, id)
);
