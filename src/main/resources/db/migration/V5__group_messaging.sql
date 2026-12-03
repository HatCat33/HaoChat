CREATE TABLE group_chats (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    name VARCHAR(120) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    last_sequence BIGINT NOT NULL DEFAULT 0,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    dissolved_at TIMESTAMPTZ,
    CONSTRAINT group_chats_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT group_chats_status_ck CHECK (status IN ('ACTIVE', 'DISSOLVED')),
    CONSTRAINT group_chats_sequence_ck CHECK (last_sequence >= 0),
    CONSTRAINT group_chats_creator_fk FOREIGN KEY (tenant_id, created_by)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE group_members (
    tenant_id UUID NOT NULL,
    group_id UUID NOT NULL,
    user_id UUID NOT NULL,
    role VARCHAR(20) NOT NULL,
    last_read_sequence BIGINT NOT NULL DEFAULT 0,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (group_id, user_id),
    CONSTRAINT group_members_role_ck CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
    CONSTRAINT group_members_read_ck CHECK (last_read_sequence >= 0),
    CONSTRAINT group_members_group_fk FOREIGN KEY (tenant_id, group_id)
        REFERENCES group_chats(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_members_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id)
);

CREATE UNIQUE INDEX group_members_one_owner_idx ON group_members (group_id) WHERE role = 'OWNER';
CREATE INDEX group_members_user_idx ON group_members (tenant_id, user_id, group_id);

CREATE TABLE group_messages (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    group_id UUID NOT NULL,
    sender_user_id UUID NOT NULL,
    client_message_id UUID NOT NULL,
    sequence BIGINT NOT NULL,
    message_type VARCHAR(20) NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT group_messages_type_ck CHECK (message_type = 'TEXT'),
    CONSTRAINT group_messages_content_ck CHECK (char_length(content) BETWEEN 1 AND 4000),
    CONSTRAINT group_messages_sequence_ck CHECK (sequence > 0),
    CONSTRAINT group_messages_sequence_uk UNIQUE (group_id, sequence),
    CONSTRAINT group_messages_idempotency_uk UNIQUE (group_id, sender_user_id, client_message_id),
    CONSTRAINT group_messages_group_fk FOREIGN KEY (tenant_id, group_id)
        REFERENCES group_chats(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_messages_sender_fk FOREIGN KEY (tenant_id, sender_user_id)
        REFERENCES users(tenant_id, id)
);

CREATE INDEX group_messages_sync_idx ON group_messages (group_id, sequence);
