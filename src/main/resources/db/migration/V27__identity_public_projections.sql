-- Public, read-only identity contracts for other modules.
-- Consumers depend on these stable projections instead of the private users/tenants tables.
CREATE VIEW identity_user_projection AS
SELECT id, tenant_id, username, display_name, status, role, employee_no, phone, email,
       manager_user_id, created_at, updated_at
FROM users;

CREATE VIEW identity_tenant_projection AS
SELECT id, tenant_code, name, status, created_at, updated_at
FROM tenants;

COMMENT ON VIEW identity_user_projection IS
    'Identity-owned stable read contract. Change this view compatibly when the private users schema evolves.';
COMMENT ON VIEW identity_tenant_projection IS
    'Identity-owned stable read contract. Change this view compatibly when the private tenants schema evolves.';
