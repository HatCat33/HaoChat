CREATE TABLE group_collection_tasks (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    group_id UUID NOT NULL,
    created_by UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(1000) NOT NULL DEFAULT '',
    due_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    closed_by UUID,
    closed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT group_collection_tasks_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT group_collection_tasks_status_ck CHECK (status IN ('OPEN','CLOSED')),
    CONSTRAINT group_collection_tasks_group_fk FOREIGN KEY (tenant_id, group_id)
        REFERENCES group_chats(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_collection_tasks_creator_fk FOREIGN KEY (tenant_id, created_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT group_collection_tasks_closer_fk FOREIGN KEY (tenant_id, closed_by)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE group_collection_fields (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    task_id UUID NOT NULL,
    field_key VARCHAR(80) NOT NULL,
    label VARCHAR(120) NOT NULL,
    field_type VARCHAR(20) NOT NULL,
    required BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL,
    CONSTRAINT group_collection_fields_type_ck CHECK (field_type IN ('TEXT','LONG_TEXT','NUMBER','DATE')),
    CONSTRAINT group_collection_fields_key_uk UNIQUE (tenant_id, task_id, field_key),
    CONSTRAINT group_collection_fields_order_uk UNIQUE (tenant_id, task_id, sort_order),
    CONSTRAINT group_collection_fields_task_fk FOREIGN KEY (tenant_id, task_id)
        REFERENCES group_collection_tasks(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE group_collection_submissions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    task_id UUID NOT NULL,
    submitter_user_id UUID NOT NULL,
    values_json JSONB NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT group_collection_submissions_user_fk FOREIGN KEY (tenant_id, submitter_user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_collection_submissions_task_fk FOREIGN KEY (tenant_id, task_id)
        REFERENCES group_collection_tasks(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_collection_submissions_user_uk UNIQUE (tenant_id, task_id, submitter_user_id)
);

CREATE INDEX group_collection_tasks_group_idx
    ON group_collection_tasks (tenant_id, group_id, status, due_at, created_at);
CREATE INDEX group_collection_submissions_task_idx
    ON group_collection_submissions (tenant_id, task_id, submitted_at);
