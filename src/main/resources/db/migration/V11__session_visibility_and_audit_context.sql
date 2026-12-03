ALTER TABLE audit_events ADD COLUMN device_id UUID;
ALTER TABLE audit_events ADD COLUMN session_id UUID;
ALTER TABLE audit_events ADD CONSTRAINT audit_events_device_fk
    FOREIGN KEY (tenant_id, device_id) REFERENCES account_devices(tenant_id, id);
ALTER TABLE audit_events ADD CONSTRAINT audit_events_session_fk
    FOREIGN KEY (session_id) REFERENCES auth_sessions(id);
CREATE INDEX audit_events_device_time_idx ON audit_events (tenant_id, device_id, created_at DESC);
CREATE INDEX audit_events_session_idx ON audit_events (session_id, created_at DESC);

WITH ranked AS (
    SELECT id, row_number() OVER (PARTITION BY tenant_id, user_id, device_id ORDER BY created_at DESC, id DESC) rn
    FROM auth_sessions WHERE revoked_at IS NULL
)
UPDATE auth_sessions SET revoked_at = CURRENT_TIMESTAMP
WHERE id IN (SELECT id FROM ranked WHERE rn > 1);
CREATE UNIQUE INDEX auth_sessions_one_active_device_uk
    ON auth_sessions (tenant_id, user_id, device_id) WHERE revoked_at IS NULL;

ALTER TABLE realtime_connection_tickets ADD COLUMN session_id UUID;
ALTER TABLE realtime_connection_tickets ADD CONSTRAINT realtime_tickets_session_fk
    FOREIGN KEY (session_id) REFERENCES auth_sessions(id);
CREATE INDEX realtime_tickets_session_idx ON realtime_connection_tickets (session_id, consumed_at);
