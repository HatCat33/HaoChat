ALTER TABLE direct_messages
    DROP CONSTRAINT direct_messages_type_ck,
    DROP CONSTRAINT direct_messages_content_ck,
    ADD COLUMN voice_duration_seconds INTEGER,
    ADD CONSTRAINT direct_messages_type_ck CHECK (message_type IN ('TEXT', 'FILE', 'VOICE')),
    ADD CONSTRAINT direct_messages_content_ck CHECK (
        (message_type = 'TEXT' AND content IS NOT NULL AND char_length(content) BETWEEN 1 AND 4000
            AND file_id IS NULL AND voice_duration_seconds IS NULL)
        OR (message_type = 'FILE' AND content IS NULL AND file_id IS NOT NULL
            AND voice_duration_seconds IS NULL)
        OR (message_type = 'VOICE' AND content IS NULL AND file_id IS NOT NULL
            AND voice_duration_seconds BETWEEN 1 AND 60));

ALTER TABLE group_messages
    DROP CONSTRAINT group_messages_type_ck,
    DROP CONSTRAINT group_messages_content_ck,
    ADD COLUMN voice_duration_seconds INTEGER,
    ADD CONSTRAINT group_messages_type_ck CHECK (message_type IN ('TEXT', 'FILE', 'VOICE')),
    ADD CONSTRAINT group_messages_content_ck CHECK (
        (message_type = 'TEXT' AND content IS NOT NULL AND char_length(content) BETWEEN 1 AND 4000
            AND file_id IS NULL AND voice_duration_seconds IS NULL)
        OR (message_type = 'FILE' AND content IS NULL AND file_id IS NOT NULL
            AND voice_duration_seconds IS NULL)
        OR (message_type = 'VOICE' AND content IS NULL AND file_id IS NOT NULL
            AND voice_duration_seconds BETWEEN 1 AND 60));

CREATE TABLE voice_message_heard_receipts (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    conversation_type VARCHAR(20) NOT NULL,
    conversation_id UUID NOT NULL,
    message_id UUID NOT NULL,
    user_id UUID NOT NULL,
    heard_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, conversation_type, message_id, user_id),
    CONSTRAINT voice_message_heard_type_ck CHECK (conversation_type IN ('DIRECT', 'GROUP')),
    CONSTRAINT voice_message_heard_conversation_message_user_uk
        UNIQUE (tenant_id, conversation_type, conversation_id, message_id, user_id),
    CONSTRAINT voice_message_heard_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX voice_message_heard_user_idx
    ON voice_message_heard_receipts (tenant_id, user_id, conversation_type, conversation_id, heard_at DESC);

