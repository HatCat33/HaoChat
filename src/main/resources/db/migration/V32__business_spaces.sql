ALTER TABLE departments
    ADD CONSTRAINT departments_tenant_id_id_uk UNIQUE (tenant_id, id);

CREATE TABLE business_spaces (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500) NOT NULL DEFAULT '',
    visibility VARCHAR(30) NOT NULL,
    visibility_department_id UUID,
    join_rule VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT business_spaces_visibility_ck CHECK (visibility IN ('TENANT','DEPARTMENT','MEMBERS_ONLY')),
    CONSTRAINT business_spaces_join_rule_ck CHECK (join_rule IN ('OPEN','APPROVAL','INVITE_ONLY')),
    CONSTRAINT business_spaces_status_ck CHECK (status IN ('ACTIVE','DISABLED')),
    CONSTRAINT business_spaces_visibility_department_ck CHECK (
        (visibility = 'DEPARTMENT' AND visibility_department_id IS NOT NULL)
        OR (visibility <> 'DEPARTMENT' AND visibility_department_id IS NULL)
    ),
    CONSTRAINT business_spaces_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT business_spaces_department_fk FOREIGN KEY (tenant_id, visibility_department_id)
        REFERENCES departments(tenant_id, id),
    CONSTRAINT business_spaces_creator_fk FOREIGN KEY (tenant_id, created_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT business_spaces_tenant_name_uk UNIQUE (tenant_id, name)
);

CREATE TABLE business_space_regions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    space_id UUID NOT NULL,
    name VARCHAR(120) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT business_space_regions_tenant_name_uk UNIQUE (tenant_id, space_id, name),
    CONSTRAINT business_space_regions_space_fk FOREIGN KEY (tenant_id, space_id)
        REFERENCES business_spaces(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE business_space_members (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    space_id UUID NOT NULL,
    user_id UUID NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    joined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    joined_by UUID,
    left_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, space_id, user_id),
    CONSTRAINT business_space_members_role_ck CHECK (role IN ('ADMIN','MEMBER')),
    CONSTRAINT business_space_members_status_ck CHECK (status IN ('ACTIVE','LEFT','REMOVED')),
    CONSTRAINT business_space_members_space_fk FOREIGN KEY (tenant_id, space_id)
        REFERENCES business_spaces(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT business_space_members_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT business_space_members_joined_by_fk FOREIGN KEY (tenant_id, joined_by)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE business_space_join_requests (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    space_id UUID NOT NULL,
    requester_user_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reason VARCHAR(500),
    handled_by UUID,
    handled_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT business_space_join_requests_status_ck CHECK (status IN ('PENDING','APPROVED','REJECTED','CANCELLED')),
    CONSTRAINT business_space_join_requests_space_fk FOREIGN KEY (tenant_id, space_id)
        REFERENCES business_spaces(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT business_space_join_requests_requester_fk FOREIGN KEY (tenant_id, requester_user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT business_space_join_requests_handler_fk FOREIGN KEY (tenant_id, handled_by)
        REFERENCES users(tenant_id, id)
);

CREATE UNIQUE INDEX business_space_join_requests_pending_uk
    ON business_space_join_requests (tenant_id, space_id, requester_user_id) WHERE status = 'PENDING';
CREATE INDEX business_spaces_visible_idx ON business_spaces (tenant_id, status, visibility, name);
CREATE INDEX business_space_members_user_idx ON business_space_members (tenant_id, user_id, status, space_id);
CREATE INDEX business_space_join_requests_space_idx
    ON business_space_join_requests (tenant_id, space_id, status, created_at);
