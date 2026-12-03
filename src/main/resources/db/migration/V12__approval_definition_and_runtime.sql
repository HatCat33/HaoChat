CREATE TABLE approval_definitions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500) NOT NULL DEFAULT '',
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    current_version INTEGER NOT NULL DEFAULT 0,
    created_by UUID NOT NULL,
    updated_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT approval_definitions_status_ck CHECK (status IN ('DRAFT', 'PUBLISHED', 'DISABLED')),
    CONSTRAINT approval_definitions_creator_fk FOREIGN KEY (tenant_id, created_by) REFERENCES users(tenant_id, id),
    CONSTRAINT approval_definitions_updater_fk FOREIGN KEY (tenant_id, updated_by) REFERENCES users(tenant_id, id)
);

CREATE INDEX approval_definitions_tenant_idx ON approval_definitions (tenant_id, status, updated_at DESC);

CREATE TABLE approval_definition_versions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    definition_id UUID NOT NULL REFERENCES approval_definitions(id),
    version_no INTEGER NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500) NOT NULL DEFAULT '',
    form_schema_json TEXT NOT NULL,
    flow_schema_json TEXT NOT NULL,
    published_by UUID NOT NULL,
    published_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, definition_id, version_no),
    CONSTRAINT approval_versions_publisher_fk FOREIGN KEY (tenant_id, published_by) REFERENCES users(tenant_id, id)
);

CREATE TABLE approval_drafts (
    definition_id UUID PRIMARY KEY REFERENCES approval_definitions(id) ON DELETE CASCADE,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    form_schema_json TEXT NOT NULL,
    flow_schema_json TEXT NOT NULL,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT approval_drafts_updater_fk FOREIGN KEY (tenant_id, updated_by) REFERENCES users(tenant_id, id)
);

CREATE TABLE approval_instances (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    definition_id UUID NOT NULL REFERENCES approval_definitions(id),
    definition_version_id UUID NOT NULL REFERENCES approval_definition_versions(id),
    applicant_user_id UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    form_data_json TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    current_step INTEGER NOT NULL DEFAULT 0,
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT approval_instances_status_ck CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT approval_instances_applicant_fk FOREIGN KEY (tenant_id, applicant_user_id) REFERENCES users(tenant_id, id)
);

CREATE INDEX approval_instances_applicant_idx ON approval_instances (tenant_id, applicant_user_id, submitted_at DESC);

CREATE TABLE approval_tasks (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    instance_id UUID NOT NULL REFERENCES approval_instances(id) ON DELETE CASCADE,
    step_index INTEGER NOT NULL,
    step_name VARCHAR(120) NOT NULL,
    mode VARCHAR(20) NOT NULL,
    assignee_user_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    decision VARCHAR(20),
    opinion VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    decided_at TIMESTAMPTZ,
    UNIQUE (tenant_id, instance_id, step_index, assignee_user_id),
    CONSTRAINT approval_tasks_mode_ck CHECK (mode IN ('SINGLE', 'ANY', 'ALL')),
    CONSTRAINT approval_tasks_status_ck CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT approval_tasks_decision_ck CHECK (decision IS NULL OR decision IN ('APPROVE', 'REJECT')),
    CONSTRAINT approval_tasks_assignee_fk FOREIGN KEY (tenant_id, assignee_user_id) REFERENCES users(tenant_id, id)
);

CREATE INDEX approval_tasks_assignee_idx ON approval_tasks (tenant_id, assignee_user_id, status, created_at DESC);

CREATE TABLE approval_watchers (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    instance_id UUID NOT NULL REFERENCES approval_instances(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, instance_id, user_id),
    CONSTRAINT approval_watchers_user_fk FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id)
);

CREATE TABLE approval_traces (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    instance_id UUID NOT NULL REFERENCES approval_instances(id) ON DELETE CASCADE,
    actor_user_id UUID NOT NULL,
    action VARCHAR(40) NOT NULL,
    opinion VARCHAR(1000),
    from_step INTEGER,
    to_step INTEGER,
    from_status VARCHAR(20),
    to_status VARCHAR(20),
    device_id UUID,
    session_id UUID,
    request_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT approval_traces_actor_fk FOREIGN KEY (tenant_id, actor_user_id) REFERENCES users(tenant_id, id)
);

CREATE INDEX approval_traces_instance_idx ON approval_traces (tenant_id, instance_id, created_at, id);
