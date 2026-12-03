ALTER TABLE users ADD COLUMN employee_no VARCHAR(80);
ALTER TABLE users ADD COLUMN phone VARCHAR(40);
ALTER TABLE users ADD COLUMN email VARCHAR(200);
ALTER TABLE users ADD COLUMN manager_user_id UUID REFERENCES users(id);

CREATE UNIQUE INDEX users_tenant_employee_no_uk ON users (tenant_id, employee_no)
    WHERE employee_no IS NOT NULL;

CREATE TABLE departments (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    parent_id UUID REFERENCES departments(id),
    name VARCHAR(120) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT departments_status_ck CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT departments_tenant_name_uk UNIQUE NULLS NOT DISTINCT (tenant_id, parent_id, name)
);

CREATE TABLE positions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT positions_status_ck CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT positions_tenant_name_uk UNIQUE (tenant_id, name)
);

CREATE TABLE department_memberships (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    department_id UUID NOT NULL REFERENCES departments(id),
    user_id UUID NOT NULL REFERENCES users(id),
    position_id UUID REFERENCES positions(id),
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (department_id, user_id)
);

CREATE UNIQUE INDEX department_memberships_primary_uk ON department_memberships (tenant_id, user_id)
    WHERE is_primary;

CREATE TABLE organization_permissions (
    code VARCHAR(100) PRIMARY KEY,
    name VARCHAR(120) NOT NULL
);

INSERT INTO organization_permissions (code, name) VALUES
    ('org.department.manage', '管理部门'),
    ('org.position.manage', '管理岗位'),
    ('org.member.manage', '管理成员组织资料'),
    ('org.member.sensitive.read', '查看成员敏感资料'),
    ('org.role.manage', '管理角色与授权'),
    ('audit.organization.read', '查看组织审计');

CREATE TABLE organization_roles (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT organization_roles_tenant_name_uk UNIQUE (tenant_id, name)
);

CREATE TABLE organization_role_permissions (
    role_id UUID NOT NULL REFERENCES organization_roles(id) ON DELETE CASCADE,
    permission_code VARCHAR(100) NOT NULL REFERENCES organization_permissions(code),
    PRIMARY KEY (role_id, permission_code)
);

CREATE TABLE organization_role_assignments (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    user_id UUID NOT NULL REFERENCES users(id),
    role_id UUID NOT NULL REFERENCES organization_roles(id) ON DELETE CASCADE,
    scope_type VARCHAR(20) NOT NULL,
    scope_department_id UUID REFERENCES departments(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT organization_role_assignments_scope_ck CHECK (
        (scope_type = 'TENANT' AND scope_department_id IS NULL)
        OR (scope_type = 'DEPARTMENT' AND scope_department_id IS NOT NULL)
        OR (scope_type = 'SELF' AND scope_department_id IS NULL)
    ),
    CONSTRAINT organization_role_assignments_uk UNIQUE NULLS NOT DISTINCT
        (user_id, role_id, scope_type, scope_department_id)
);

CREATE INDEX departments_tenant_parent_idx ON departments (tenant_id, parent_id, status);
CREATE INDEX department_memberships_user_idx ON department_memberships (tenant_id, user_id);
CREATE INDEX organization_role_assignments_user_idx ON organization_role_assignments (tenant_id, user_id);
