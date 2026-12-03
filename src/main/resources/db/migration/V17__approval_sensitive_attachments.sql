CREATE TABLE approval_attachments (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    instance_id UUID NOT NULL REFERENCES approval_instances(id) ON DELETE CASCADE,
    file_id UUID NOT NULL,
    attached_by UUID NOT NULL,
    attached_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, instance_id, file_id),
    CONSTRAINT approval_attachments_file_fk FOREIGN KEY (tenant_id, file_id)
        REFERENCES stored_files(tenant_id, id),
    CONSTRAINT approval_attachments_actor_fk FOREIGN KEY (tenant_id, attached_by)
        REFERENCES users(tenant_id, id)
);

ALTER TABLE file_permissions DROP CONSTRAINT file_permissions_source_ck;
ALTER TABLE file_permissions ADD CONSTRAINT file_permissions_source_ck
    CHECK (source_type IN ('OWNER', 'DIRECT', 'GROUP', 'MANUAL', 'APPROVAL'));
