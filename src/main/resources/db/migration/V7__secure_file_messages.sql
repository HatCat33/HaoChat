CREATE TABLE stored_files (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    owner_user_id UUID NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    storage_name VARCHAR(100) NOT NULL UNIQUE,
    media_type VARCHAR(120) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256 CHAR(64) NOT NULL,
    preview_supported BOOLEAN NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT stored_files_size_ck CHECK (size_bytes > 0),
    CONSTRAINT stored_files_status_ck CHECK (status IN ('AVAILABLE', 'QUARANTINED')),
    CONSTRAINT stored_files_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT stored_files_owner_fk FOREIGN KEY (tenant_id, owner_user_id)
        REFERENCES users(tenant_id, id)
);

CREATE INDEX stored_files_hash_idx ON stored_files (tenant_id, sha256);

CREATE TABLE file_permissions (
    tenant_id UUID NOT NULL,
    file_id UUID NOT NULL,
    user_id UUID NOT NULL,
    permission VARCHAR(30) NOT NULL,
    source_type VARCHAR(20) NOT NULL,
    source_id UUID NOT NULL,
    granted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (file_id, user_id, permission, source_type, source_id),
    CONSTRAINT file_permissions_permission_ck CHECK (permission IN
        ('VIEW_METADATA', 'PREVIEW', 'DOWNLOAD', 'FORWARD')),
    CONSTRAINT file_permissions_source_ck CHECK (source_type IN ('OWNER', 'DIRECT', 'GROUP')),
    CONSTRAINT file_permissions_file_fk FOREIGN KEY (tenant_id, file_id)
        REFERENCES stored_files(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT file_permissions_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX file_permissions_user_idx ON file_permissions (tenant_id, user_id, file_id, permission);

CREATE TABLE file_access_tickets (
    ticket_hash CHAR(64) PRIMARY KEY,
    tenant_id UUID NOT NULL,
    file_id UUID NOT NULL,
    user_id UUID NOT NULL,
    action VARCHAR(20) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT file_access_tickets_action_ck CHECK (action IN ('PREVIEW', 'DOWNLOAD')),
    CONSTRAINT file_access_tickets_file_fk FOREIGN KEY (tenant_id, file_id)
        REFERENCES stored_files(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT file_access_tickets_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX file_access_tickets_expiry_idx ON file_access_tickets (expires_at);

ALTER TABLE direct_messages
    DROP CONSTRAINT direct_messages_type_ck,
    DROP CONSTRAINT direct_messages_content_ck,
    ALTER COLUMN content DROP NOT NULL,
    ADD COLUMN file_id UUID,
    ADD CONSTRAINT direct_messages_type_ck CHECK (message_type IN ('TEXT', 'FILE')),
    ADD CONSTRAINT direct_messages_content_ck CHECK (
        (message_type = 'TEXT' AND content IS NOT NULL AND char_length(content) BETWEEN 1 AND 4000 AND file_id IS NULL)
        OR (message_type = 'FILE' AND content IS NULL AND file_id IS NOT NULL)),
    ADD CONSTRAINT direct_messages_file_fk FOREIGN KEY (tenant_id, file_id)
        REFERENCES stored_files(tenant_id, id);

ALTER TABLE group_messages
    DROP CONSTRAINT group_messages_type_ck,
    DROP CONSTRAINT group_messages_content_ck,
    ALTER COLUMN content DROP NOT NULL,
    ADD COLUMN file_id UUID,
    ADD CONSTRAINT group_messages_type_ck CHECK (message_type IN ('TEXT', 'FILE')),
    ADD CONSTRAINT group_messages_content_ck CHECK (
        (message_type = 'TEXT' AND content IS NOT NULL AND char_length(content) BETWEEN 1 AND 4000 AND file_id IS NULL)
        OR (message_type = 'FILE' AND content IS NULL AND file_id IS NOT NULL)),
    ADD CONSTRAINT group_messages_file_fk FOREIGN KEY (tenant_id, file_id)
        REFERENCES stored_files(tenant_id, id);
