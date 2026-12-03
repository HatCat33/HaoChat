ALTER TABLE approval_instances DROP CONSTRAINT approval_instances_status_ck;
ALTER TABLE approval_instances ADD CONSTRAINT approval_instances_status_ck
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN'));

CREATE TABLE approval_task_transfers (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    instance_id UUID NOT NULL REFERENCES approval_instances(id) ON DELETE CASCADE,
    task_id UUID NOT NULL REFERENCES approval_tasks(id) ON DELETE CASCADE,
    from_user_id UUID NOT NULL,
    to_user_id UUID NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    transferred_by UUID NOT NULL,
    transferred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT approval_transfers_from_fk FOREIGN KEY (tenant_id, from_user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT approval_transfers_to_fk FOREIGN KEY (tenant_id, to_user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT approval_transfers_actor_fk FOREIGN KEY (tenant_id, transferred_by) REFERENCES users(tenant_id, id),
    CONSTRAINT approval_transfers_distinct_ck CHECK (from_user_id <> to_user_id)
);

CREATE INDEX approval_transfers_instance_idx
    ON approval_task_transfers (tenant_id, instance_id, transferred_at, id);

ALTER TABLE in_app_notifications DROP CONSTRAINT in_app_notifications_type_ck;
ALTER TABLE in_app_notifications ADD CONSTRAINT in_app_notifications_type_ck CHECK (notification_type IN
    ('GROUP_INVITED', 'GROUP_ANNOUNCEMENT', 'GROUP_MENTION', 'GROUP_MENTION_ALL',
     'APPROVAL_REMINDER', 'APPROVAL_TRANSFERRED'));
ALTER TABLE in_app_notifications DROP CONSTRAINT in_app_notifications_resource_type_ck;
ALTER TABLE in_app_notifications ADD CONSTRAINT in_app_notifications_resource_type_ck
    CHECK (resource_type IN ('GROUP', 'ANNOUNCEMENT', 'MESSAGE', 'APPROVAL'));
