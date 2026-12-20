ALTER TABLE users
    ADD COLUMN member_type VARCHAR(20) NOT NULL DEFAULT 'INTERNAL',
    ADD COLUMN external_organization VARCHAR(200),
    ADD CONSTRAINT users_member_type_ck CHECK (member_type IN ('INTERNAL', 'EXTERNAL', 'VISITOR')),
    ADD CONSTRAINT users_external_organization_ck CHECK (
        (member_type = 'INTERNAL' AND external_organization IS NULL)
        OR member_type IN ('EXTERNAL', 'VISITOR')
    );

CREATE TABLE contact_preferences (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    owner_user_id UUID NOT NULL,
    contact_user_id UUID NOT NULL,
    favorite BOOLEAN NOT NULL DEFAULT FALSE,
    blocked BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, owner_user_id, contact_user_id),
    CONSTRAINT contact_preferences_not_self_ck CHECK (owner_user_id <> contact_user_id),
    CONSTRAINT contact_preferences_owner_fk FOREIGN KEY (tenant_id, owner_user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT contact_preferences_contact_fk FOREIGN KEY (tenant_id, contact_user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX contact_preferences_contact_blocked_idx
    ON contact_preferences (tenant_id, contact_user_id, owner_user_id)
    WHERE blocked;

ALTER TABLE group_chats
    ADD COLUMN group_type VARCHAR(30) NOT NULL DEFAULT 'STANDARD',
    ADD COLUMN template_key VARCHAR(80),
    ADD CONSTRAINT group_chats_type_ck
        CHECK (group_type IN ('STANDARD', 'DEPARTMENT', 'PROJECT', 'BUSINESS_SPACE'));

CREATE TABLE group_templates (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    template_key VARCHAR(80) NOT NULL,
    name VARCHAR(120) NOT NULL,
    group_type VARCHAR(30) NOT NULL,
    description VARCHAR(500) NOT NULL DEFAULT '',
    mute_all BOOLEAN NOT NULL DEFAULT FALSE,
    member_list_visibility VARCHAR(20) NOT NULL DEFAULT 'ALL_MEMBERS',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT group_templates_type_ck
        CHECK (group_type IN ('STANDARD', 'DEPARTMENT', 'PROJECT', 'BUSINESS_SPACE')),
    CONSTRAINT group_templates_visibility_ck
        CHECK (member_list_visibility IN ('ALL_MEMBERS', 'MANAGERS_ONLY')),
    CONSTRAINT group_templates_creator_fk FOREIGN KEY (tenant_id, created_by)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_templates_tenant_key_uk UNIQUE (tenant_id, template_key)
);

CREATE INDEX group_templates_active_idx ON group_templates (tenant_id, active, name);

CREATE OR REPLACE VIEW identity_user_projection AS
SELECT id, tenant_id, username, display_name, status, role, employee_no, phone, email,
       manager_user_id, created_at, updated_at, member_type, external_organization
FROM users;

COMMENT ON VIEW identity_user_projection IS
    'Identity-owned stable read contract including enterprise member classification.';
