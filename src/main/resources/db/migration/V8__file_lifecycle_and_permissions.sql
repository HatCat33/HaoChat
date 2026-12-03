ALTER TABLE stored_files
    DROP CONSTRAINT stored_files_status_ck,
    ADD COLUMN current_version INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN location_code VARCHAR(40) NOT NULL DEFAULT 'CHAT',
    ADD COLUMN source_file_id UUID,
    ADD COLUMN source_version INTEGER,
    ADD COLUMN retention_until TIMESTAMPTZ,
    ADD COLUMN legal_hold BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN watermark_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT stored_files_status_ck CHECK (status IN ('AVAILABLE', 'QUARANTINED', 'DELETED', 'PURGED')),
    ADD CONSTRAINT stored_files_version_ck CHECK (current_version > 0),
    ADD CONSTRAINT stored_files_location_ck CHECK (location_code IN ('CHAT', 'PERSONAL', 'TEAM')),
    ADD CONSTRAINT stored_files_source_fk FOREIGN KEY (tenant_id, source_file_id)
        REFERENCES stored_files(tenant_id, id);

CREATE TABLE file_versions (
    tenant_id UUID NOT NULL,
    file_id UUID NOT NULL,
    version_no INTEGER NOT NULL,
    storage_name VARCHAR(100) NOT NULL UNIQUE,
    media_type VARCHAR(120) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256 CHAR(64) NOT NULL,
    created_by UUID NOT NULL,
    source_version INTEGER,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (file_id, version_no),
    CONSTRAINT file_versions_no_ck CHECK (version_no > 0),
    CONSTRAINT file_versions_size_ck CHECK (size_bytes > 0),
    CONSTRAINT file_versions_file_fk FOREIGN KEY (tenant_id, file_id)
        REFERENCES stored_files(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT file_versions_creator_fk FOREIGN KEY (tenant_id, created_by)
        REFERENCES users(tenant_id, id)
);

INSERT INTO file_versions
    (tenant_id, file_id, version_no, storage_name, media_type, size_bytes, sha256, created_by, created_at)
SELECT tenant_id, id, 1, storage_name, media_type, size_bytes, sha256, owner_user_id, created_at
FROM stored_files;

ALTER TABLE file_permissions
    DROP CONSTRAINT file_permissions_permission_ck,
    DROP CONSTRAINT file_permissions_source_ck,
    ADD CONSTRAINT file_permissions_permission_ck CHECK (permission IN
        ('VIEW_METADATA', 'PREVIEW', 'DOWNLOAD', 'FORWARD', 'EDIT_CONTENT', 'CREATE_VERSION',
         'RENAME', 'MOVE', 'COPY', 'DELETE', 'RESTORE', 'MANAGE_PERMISSIONS', 'PURGE')),
    ADD CONSTRAINT file_permissions_source_ck CHECK (source_type IN ('OWNER', 'DIRECT', 'GROUP', 'MANUAL'));

INSERT INTO file_permissions (tenant_id, file_id, user_id, permission, source_type, source_id)
SELECT tenant_id, id, owner_user_id, permission, 'OWNER', id
FROM stored_files
CROSS JOIN (VALUES
    ('EDIT_CONTENT'), ('CREATE_VERSION'), ('RENAME'), ('MOVE'), ('COPY'), ('DELETE'),
    ('RESTORE'), ('MANAGE_PERMISSIONS'), ('PURGE')) AS owner_permissions(permission)
ON CONFLICT DO NOTHING;

ALTER TABLE file_access_tickets
    ADD COLUMN version_no INTEGER;

UPDATE file_access_tickets t
SET version_no = f.current_version
FROM stored_files f
WHERE f.tenant_id = t.tenant_id AND f.id = t.file_id;

ALTER TABLE file_access_tickets
    ALTER COLUMN version_no SET NOT NULL,
    ADD CONSTRAINT file_access_tickets_version_fk FOREIGN KEY (file_id, version_no)
        REFERENCES file_versions(file_id, version_no) ON DELETE CASCADE;

CREATE TABLE tenant_file_policies (
    tenant_id UUID PRIMARY KEY REFERENCES tenants(id) ON DELETE CASCADE,
    external_sharing_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    watermark_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT tenant_file_policies_updater_fk FOREIGN KEY (tenant_id, updated_by)
        REFERENCES users(tenant_id, id)
);

INSERT INTO tenant_file_policies (tenant_id, updated_by)
SELECT t.id, u.id
FROM tenants t
JOIN LATERAL (
    SELECT id FROM users WHERE tenant_id = t.id AND role = 'TENANT_ADMIN' ORDER BY created_at LIMIT 1
) u ON TRUE;
