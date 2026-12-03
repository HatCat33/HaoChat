ALTER TABLE users ADD CONSTRAINT users_tenant_id_id_uk UNIQUE (tenant_id, id);

CREATE TABLE direct_conversations (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    participant_low_id UUID NOT NULL,
    participant_high_id UUID NOT NULL,
    last_sequence BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT direct_conversations_pair_ck CHECK (participant_low_id <> participant_high_id),
    CONSTRAINT direct_conversations_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT direct_conversations_pair_uk UNIQUE (tenant_id, participant_low_id, participant_high_id),
    CONSTRAINT direct_conversations_low_user_fk FOREIGN KEY (tenant_id, participant_low_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT direct_conversations_high_user_fk FOREIGN KEY (tenant_id, participant_high_id)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE direct_conversation_members (
    tenant_id UUID NOT NULL,
    conversation_id UUID NOT NULL,
    user_id UUID NOT NULL,
    last_read_sequence BIGINT NOT NULL DEFAULT 0,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (conversation_id, user_id),
    CONSTRAINT direct_conversation_members_read_ck CHECK (last_read_sequence >= 0),
    CONSTRAINT direct_conversation_members_conversation_fk FOREIGN KEY (tenant_id, conversation_id)
        REFERENCES direct_conversations(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT direct_conversation_members_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE direct_messages (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    conversation_id UUID NOT NULL,
    sender_user_id UUID NOT NULL,
    client_message_id UUID NOT NULL,
    sequence BIGINT NOT NULL,
    message_type VARCHAR(20) NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT direct_messages_type_ck CHECK (message_type = 'TEXT'),
    CONSTRAINT direct_messages_content_ck CHECK (char_length(content) BETWEEN 1 AND 4000),
    CONSTRAINT direct_messages_sequence_ck CHECK (sequence > 0),
    CONSTRAINT direct_messages_sequence_uk UNIQUE (conversation_id, sequence),
    CONSTRAINT direct_messages_idempotency_uk UNIQUE (conversation_id, sender_user_id, client_message_id),
    CONSTRAINT direct_messages_conversation_fk FOREIGN KEY (tenant_id, conversation_id)
        REFERENCES direct_conversations(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT direct_messages_sender_fk FOREIGN KEY (tenant_id, sender_user_id)
        REFERENCES users(tenant_id, id)
);

CREATE INDEX direct_conversation_members_user_idx
    ON direct_conversation_members (tenant_id, user_id, conversation_id);
CREATE INDEX direct_messages_sync_idx ON direct_messages (conversation_id, sequence);

CREATE TABLE realtime_connection_tickets (
    ticket_hash CHAR(64) PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    user_id UUID NOT NULL REFERENCES users(id),
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX realtime_connection_tickets_expiry_idx
    ON realtime_connection_tickets (expires_at) WHERE consumed_at IS NULL;
