ALTER TABLE group_chats
    ADD COLUMN description VARCHAR(500) NOT NULL DEFAULT '',
    ADD COLUMN mute_all BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN member_list_visibility VARCHAR(20) NOT NULL DEFAULT 'ALL_MEMBERS',
    ADD CONSTRAINT group_chats_member_list_visibility_ck
        CHECK (member_list_visibility IN ('ALL_MEMBERS', 'MANAGERS_ONLY'));

ALTER TABLE group_members
    ADD COLUMN muted_until TIMESTAMPTZ;

CREATE TABLE group_announcements (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    group_id UUID NOT NULL,
    content VARCHAR(2000) NOT NULL,
    published_by UUID NOT NULL,
    published_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT group_announcements_content_ck CHECK (char_length(content) BETWEEN 1 AND 2000),
    CONSTRAINT group_announcements_group_fk FOREIGN KEY (tenant_id, group_id)
        REFERENCES group_chats(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_announcements_publisher_fk FOREIGN KEY (tenant_id, published_by)
        REFERENCES users(tenant_id, id)
);

CREATE INDEX group_announcements_latest_idx ON group_announcements (group_id, published_at DESC);

CREATE TABLE group_announcement_confirmations (
    tenant_id UUID NOT NULL,
    announcement_id UUID NOT NULL REFERENCES group_announcements(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    confirmed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (announcement_id, user_id),
    CONSTRAINT group_announcement_confirmations_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE group_message_mentions (
    tenant_id UUID NOT NULL,
    message_id UUID NOT NULL REFERENCES group_messages(id) ON DELETE CASCADE,
    mentioned_user_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (message_id, mentioned_user_id),
    CONSTRAINT group_message_mentions_user_fk FOREIGN KEY (tenant_id, mentioned_user_id)
        REFERENCES users(tenant_id, id)
);

ALTER TABLE group_messages ADD COLUMN mention_all BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE conversation_preferences (
    tenant_id UUID NOT NULL,
    user_id UUID NOT NULL,
    conversation_type VARCHAR(20) NOT NULL,
    conversation_id UUID NOT NULL,
    pinned BOOLEAN NOT NULL DEFAULT FALSE,
    muted BOOLEAN NOT NULL DEFAULT FALSE,
    draft VARCHAR(4000) NOT NULL DEFAULT '',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, user_id, conversation_type, conversation_id),
    CONSTRAINT conversation_preferences_type_ck CHECK (conversation_type IN ('DIRECT', 'GROUP')),
    CONSTRAINT conversation_preferences_draft_ck CHECK (char_length(draft) <= 4000),
    CONSTRAINT conversation_preferences_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX conversation_preferences_sort_idx
    ON conversation_preferences (tenant_id, user_id, pinned DESC, updated_at DESC);

CREATE TABLE in_app_notifications (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    user_id UUID NOT NULL,
    notification_type VARCHAR(40) NOT NULL,
    actor_user_id UUID,
    resource_type VARCHAR(20) NOT NULL,
    resource_id UUID NOT NULL,
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT in_app_notifications_type_ck CHECK (notification_type IN
        ('GROUP_INVITED', 'GROUP_ANNOUNCEMENT', 'GROUP_MENTION', 'GROUP_MENTION_ALL')),
    CONSTRAINT in_app_notifications_resource_type_ck CHECK (resource_type IN ('GROUP', 'ANNOUNCEMENT', 'MESSAGE')),
    CONSTRAINT in_app_notifications_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT in_app_notifications_actor_fk FOREIGN KEY (tenant_id, actor_user_id)
        REFERENCES users(tenant_id, id)
);

CREATE INDEX in_app_notifications_user_idx
    ON in_app_notifications (tenant_id, user_id, read_at, created_at DESC);
