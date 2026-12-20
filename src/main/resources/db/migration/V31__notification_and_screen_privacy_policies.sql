ALTER TABLE tenant_message_policies
    ADD COLUMN sensitive_screen_capture_blocked BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN dynamic_watermark_enabled BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE user_notification_preferences (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    user_id UUID NOT NULL,
    quiet_hours_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    quiet_start TIME,
    quiet_end TIME,
    preview_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    muted_categories VARCHAR(30)[] NOT NULL DEFAULT '{}',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, user_id),
    CONSTRAINT user_notification_preferences_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT user_notification_preferences_quiet_ck CHECK (
        (quiet_hours_enabled = FALSE AND quiet_start IS NULL AND quiet_end IS NULL)
        OR (quiet_hours_enabled = TRUE AND quiet_start IS NOT NULL AND quiet_end IS NOT NULL
            AND quiet_start <> quiet_end)
    ),
    CONSTRAINT user_notification_preferences_categories_ck CHECK (
        muted_categories <@ ARRAY['MESSAGE','GROUP','APPROVAL','FILE','ATTENDANCE']::VARCHAR(30)[]
    )
);
