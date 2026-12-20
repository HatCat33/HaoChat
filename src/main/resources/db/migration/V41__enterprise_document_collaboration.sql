ALTER TABLE stored_files
    ADD COLUMN document_kind VARCHAR(24) NOT NULL DEFAULT 'BINARY',
    ADD COLUMN folder_id UUID,
    ADD COLUMN space_type VARCHAR(24) NOT NULL DEFAULT 'PERSONAL',
    ADD COLUMN space_id UUID,
    ADD COLUMN sensitivity VARCHAR(20) NOT NULL DEFAULT 'INTERNAL',
    ADD COLUMN download_restricted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN open_with_restricted BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN ownership_type VARCHAR(16) NOT NULL DEFAULT 'USER',
    ADD COLUMN responsible_user_id UUID,
    ADD CONSTRAINT stored_files_document_kind_ck CHECK (document_kind IN ('BINARY','HAOCHAT_RICH_TEXT','HAOCHAT_TABLE','EXTERNAL_OFFICE')),
    ADD CONSTRAINT stored_files_space_type_ck CHECK (space_type IN ('PERSONAL','GROUP','BUSINESS_SPACE')),
    ADD CONSTRAINT stored_files_sensitivity_ck CHECK (sensitivity IN ('PUBLIC','INTERNAL','CONFIDENTIAL','RESTRICTED')),
    ADD CONSTRAINT stored_files_ownership_ck CHECK (ownership_type IN ('USER','ORGANIZATION')),
    ADD CONSTRAINT stored_files_responsible_fk FOREIGN KEY (tenant_id,responsible_user_id) REFERENCES users(tenant_id,id);

CREATE TABLE document_folders (
    id UUID PRIMARY KEY, tenant_id UUID NOT NULL, parent_id UUID, space_type VARCHAR(24) NOT NULL,
    space_id UUID, name VARCHAR(160) NOT NULL, created_by UUID NOT NULL, status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT document_folders_tenant_id_id_uk UNIQUE(tenant_id,id),
    CONSTRAINT document_folders_parent_fk FOREIGN KEY(tenant_id,parent_id) REFERENCES document_folders(tenant_id,id),
    CONSTRAINT document_folders_creator_fk FOREIGN KEY(tenant_id,created_by) REFERENCES users(tenant_id,id),
    CONSTRAINT document_folders_space_ck CHECK(space_type IN('PERSONAL','GROUP','BUSINESS_SPACE')),
    CONSTRAINT document_folders_status_ck CHECK(status IN('ACTIVE','DELETED')),
    CONSTRAINT document_folders_name_uk UNIQUE(tenant_id,parent_id,space_type,space_id,name)
);
ALTER TABLE stored_files ADD CONSTRAINT stored_files_folder_fk FOREIGN KEY(tenant_id,folder_id) REFERENCES document_folders(tenant_id,id);

ALTER TABLE file_versions
    ADD COLUMN document_content JSONB,
    ADD COLUMN base_version INTEGER,
    ADD COLUMN save_source VARCHAR(20) NOT NULL DEFAULT 'UPLOAD',
    ADD CONSTRAINT file_versions_save_source_ck CHECK(save_source IN('UPLOAD','AUTO_SAVE','MANUAL_SAVE','RESTORE','TEMPLATE','OFFICE_CALLBACK')),
    ADD CONSTRAINT file_versions_document_size_ck CHECK(document_content IS NULL OR octet_length(document_content::text)<=2097152);

CREATE TABLE document_templates (
    id UUID PRIMARY KEY, tenant_id UUID NOT NULL, name VARCHAR(160) NOT NULL, document_kind VARCHAR(24) NOT NULL,
    content_json JSONB NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE, created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT document_templates_creator_fk FOREIGN KEY(tenant_id,created_by) REFERENCES users(tenant_id,id),
    CONSTRAINT document_templates_kind_ck CHECK(document_kind IN('HAOCHAT_RICH_TEXT','HAOCHAT_TABLE')),
    CONSTRAINT document_templates_content_size_ck CHECK(octet_length(content_json::text)<=2097152)
);

CREATE TABLE document_drafts (
    tenant_id UUID NOT NULL, file_id UUID NOT NULL, user_id UUID NOT NULL, base_version INTEGER NOT NULL,
    content_json JSONB NOT NULL, idempotency_key VARCHAR(120) NOT NULL, updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY(file_id,user_id),
    CONSTRAINT document_drafts_file_fk FOREIGN KEY(tenant_id,file_id) REFERENCES stored_files(tenant_id,id) ON DELETE CASCADE,
    CONSTRAINT document_drafts_user_fk FOREIGN KEY(tenant_id,user_id) REFERENCES users(tenant_id,id),
    CONSTRAINT document_drafts_base_ck CHECK(base_version>0),
    CONSTRAINT document_drafts_content_size_ck CHECK(octet_length(content_json::text)<=2097152),
    CONSTRAINT document_drafts_idem_uk UNIQUE(tenant_id,user_id,idempotency_key)
);

CREATE TABLE document_favorites (
    tenant_id UUID NOT NULL, file_id UUID NOT NULL, user_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(file_id,user_id),
    CONSTRAINT document_favorites_file_fk FOREIGN KEY(tenant_id,file_id) REFERENCES stored_files(tenant_id,id) ON DELETE CASCADE,
    CONSTRAINT document_favorites_user_fk FOREIGN KEY(tenant_id,user_id) REFERENCES users(tenant_id,id) ON DELETE CASCADE
);

ALTER TABLE file_permissions
    ADD COLUMN subject_type VARCHAR(24) NOT NULL DEFAULT 'USER',
    ADD COLUMN subject_id UUID,
    ADD COLUMN expires_at TIMESTAMPTZ,
    ADD COLUMN granted_by UUID,
    ADD COLUMN delegated BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN revoked_at TIMESTAMPTZ,
    ADD COLUMN source_explanation VARCHAR(240),
    DROP CONSTRAINT file_permissions_permission_ck,
    DROP CONSTRAINT file_permissions_source_ck,
    ADD CONSTRAINT file_permissions_permission_ck CHECK(permission IN(
        'VIEW_METADATA','PREVIEW','DOWNLOAD','FORWARD','EDIT_CONTENT','CREATE_VERSION','VERSION_READ','VERSION_RESTORE',
        'RENAME','MOVE','COPY','EXTERNAL_SHARE','DELETE','RESTORE','MANAGE_PERMISSIONS','PURGE','OWNERSHIP_TRANSFER','AUDIT_READ')),
    ADD CONSTRAINT file_permissions_source_ck CHECK(source_type IN('OWNER','DIRECT','GROUP','MANUAL','APPROVAL','ROLE','DEPARTMENT','BUSINESS_SPACE')),
    ADD CONSTRAINT file_permissions_subject_ck CHECK(subject_type IN('USER','ROLE','DEPARTMENT','GROUP','BUSINESS_SPACE')),
    ADD CONSTRAINT file_permissions_grantor_fk FOREIGN KEY(tenant_id,granted_by) REFERENCES users(tenant_id,id);
UPDATE file_permissions SET subject_id=user_id,granted_by=user_id,source_explanation=source_type WHERE subject_id IS NULL;
INSERT INTO file_permissions(tenant_id,file_id,user_id,permission,source_type,source_id,subject_type,subject_id,granted_by,delegated,source_explanation)
SELECT f.tenant_id,f.id,f.owner_user_id,p.permission,'OWNER',f.id,'USER',f.owner_user_id,f.owner_user_id,TRUE,'OWNER'
FROM stored_files f CROSS JOIN (VALUES('VERSION_READ'),('VERSION_RESTORE'),('EXTERNAL_SHARE'),('OWNERSHIP_TRANSFER'),('AUDIT_READ')) p(permission)
ON CONFLICT DO NOTHING;

ALTER TABLE tenant_file_policies
    ADD COLUMN retention_days INTEGER NOT NULL DEFAULT 30,
    ADD COLUMN dynamic_watermark_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN external_office_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN external_office_adapter VARCHAR(40) NOT NULL DEFAULT 'disabled',
    ADD CONSTRAINT tenant_file_policies_retention_ck CHECK(retention_days BETWEEN 1 AND 3650),
    ADD CONSTRAINT tenant_file_policies_office_adapter_ck CHECK(external_office_adapter IN('disabled','onlyoffice-compatible','collabora-compatible'));

CREATE TABLE document_command_results (
    tenant_id UUID NOT NULL, actor_user_id UUID NOT NULL, idempotency_key VARCHAR(120) NOT NULL,
    file_id UUID NOT NULL, version_no INTEGER NOT NULL, command_type VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY(tenant_id,actor_user_id,idempotency_key),
    CONSTRAINT document_command_file_fk FOREIGN KEY(tenant_id,file_id) REFERENCES stored_files(tenant_id,id),
    CONSTRAINT document_command_actor_fk FOREIGN KEY(tenant_id,actor_user_id) REFERENCES users(tenant_id,id)
);

CREATE TABLE document_batch_operations (
    id UUID PRIMARY KEY, tenant_id UUID NOT NULL, actor_user_id UUID NOT NULL, operation VARCHAR(30) NOT NULL,
    request_id VARCHAR(100), created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT document_batch_actor_fk FOREIGN KEY(tenant_id,actor_user_id) REFERENCES users(tenant_id,id)
);
CREATE TABLE document_batch_results (
    batch_id UUID NOT NULL REFERENCES document_batch_operations(id) ON DELETE CASCADE, file_id UUID NOT NULL,
    success BOOLEAN NOT NULL, error_code VARCHAR(80), message VARCHAR(240), PRIMARY KEY(batch_id,file_id)
);

CREATE TABLE document_purge_confirmations (
    token_hash CHAR(64) PRIMARY KEY, tenant_id UUID NOT NULL, file_id UUID NOT NULL, actor_user_id UUID NOT NULL,
    expected_version INTEGER NOT NULL, expires_at TIMESTAMPTZ NOT NULL, consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT document_purge_file_fk FOREIGN KEY(tenant_id,file_id) REFERENCES stored_files(tenant_id,id),
    CONSTRAINT document_purge_actor_fk FOREIGN KEY(tenant_id,actor_user_id) REFERENCES users(tenant_id,id)
);

CREATE TABLE document_external_share_authorizations (
    id UUID PRIMARY KEY, tenant_id UUID NOT NULL, file_id UUID NOT NULL, created_by UUID NOT NULL,
    approval_reference VARCHAR(160) NOT NULL, recipient_hint VARCHAR(160) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'AUTHORIZED', expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP, revoked_at TIMESTAMPTZ,
    CONSTRAINT document_external_share_file_fk FOREIGN KEY(tenant_id,file_id) REFERENCES stored_files(tenant_id,id),
    CONSTRAINT document_external_share_creator_fk FOREIGN KEY(tenant_id,created_by) REFERENCES users(tenant_id,id),
    CONSTRAINT document_external_share_status_ck CHECK(status IN('AUTHORIZED','REVOKED','EXPIRED'))
);

CREATE INDEX stored_files_document_center_idx ON stored_files(tenant_id,space_type,space_id,folder_id,created_at DESC);
CREATE INDEX document_drafts_user_idx ON document_drafts(tenant_id,user_id,updated_at DESC);
CREATE INDEX file_permissions_subject_idx ON file_permissions(tenant_id,subject_type,subject_id,file_id,permission) WHERE revoked_at IS NULL;
CREATE INDEX file_permissions_expiry_idx ON file_permissions(expires_at) WHERE expires_at IS NOT NULL AND revoked_at IS NULL;
CREATE INDEX document_purge_expiry_idx ON document_purge_confirmations(expires_at) WHERE consumed_at IS NULL;
CREATE INDEX document_external_share_file_idx ON document_external_share_authorizations(tenant_id,file_id,created_at DESC);
