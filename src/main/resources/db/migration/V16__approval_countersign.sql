CREATE TABLE approval_task_countersigns (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    instance_id UUID NOT NULL REFERENCES approval_instances(id) ON DELETE CASCADE,
    source_task_id UUID NOT NULL REFERENCES approval_tasks(id),
    added_task_id UUID NOT NULL REFERENCES approval_tasks(id),
    added_user_id UUID NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    added_by UUID NOT NULL,
    added_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT approval_countersigns_added_user_fk FOREIGN KEY (tenant_id, added_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT approval_countersigns_actor_fk FOREIGN KEY (tenant_id, added_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT approval_countersigns_task_uk UNIQUE (tenant_id, added_task_id)
);

CREATE INDEX approval_countersigns_instance_idx
    ON approval_task_countersigns (tenant_id, instance_id, added_at, id);

ALTER TABLE in_app_notifications DROP CONSTRAINT in_app_notifications_type_ck;
ALTER TABLE in_app_notifications ADD CONSTRAINT in_app_notifications_type_ck CHECK (notification_type IN
    ('GROUP_INVITED', 'GROUP_ANNOUNCEMENT', 'GROUP_MENTION', 'GROUP_MENTION_ALL',
     'APPROVAL_REMINDER', 'APPROVAL_TRANSFERRED', 'APPROVAL_RETURNED', 'APPROVAL_COUNTERSIGNED'));
