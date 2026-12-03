ALTER TABLE approval_tasks ADD COLUMN round_no INTEGER NOT NULL DEFAULT 1;

ALTER TABLE approval_tasks
    DROP CONSTRAINT approval_tasks_tenant_id_instance_id_step_index_assignee_us_key;
ALTER TABLE approval_tasks
    ADD CONSTRAINT approval_tasks_step_round_assignee_uk
    UNIQUE (tenant_id, instance_id, step_index, round_no, assignee_user_id);

ALTER TABLE in_app_notifications DROP CONSTRAINT in_app_notifications_type_ck;
ALTER TABLE in_app_notifications ADD CONSTRAINT in_app_notifications_type_ck CHECK (notification_type IN
    ('GROUP_INVITED', 'GROUP_ANNOUNCEMENT', 'GROUP_MENTION', 'GROUP_MENTION_ALL',
     'APPROVAL_REMINDER', 'APPROVAL_TRANSFERRED', 'APPROVAL_RETURNED'));
