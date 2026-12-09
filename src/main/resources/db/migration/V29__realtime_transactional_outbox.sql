CREATE TABLE realtime_outbox_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    target_user_id UUID NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    event_version SMALLINT NOT NULL DEFAULT 1,
    payload_json JSONB NOT NULL,
    idempotency_key VARCHAR(200) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    locked_by VARCHAR(120),
    locked_until TIMESTAMPTZ,
    last_failure_code VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMPTZ,
    CONSTRAINT realtime_outbox_target_fk FOREIGN KEY (tenant_id, target_user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT realtime_outbox_idempotency_uk UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT realtime_outbox_type_ck CHECK (event_type ~ '^[a-z0-9._-]{1,80}$'),
    CONSTRAINT realtime_outbox_version_ck CHECK (event_version = 1),
    CONSTRAINT realtime_outbox_status_ck CHECK (status IN ('PENDING', 'PROCESSING', 'PUBLISHED')),
    CONSTRAINT realtime_outbox_attempt_ck CHECK (attempt_count >= 0),
    CONSTRAINT realtime_outbox_lock_ck CHECK (
        (status = 'PROCESSING' AND locked_by IS NOT NULL AND locked_until IS NOT NULL)
        OR (status <> 'PROCESSING' AND locked_by IS NULL AND locked_until IS NULL)
    ),
    CONSTRAINT realtime_outbox_published_ck CHECK (
        (status = 'PUBLISHED' AND published_at IS NOT NULL)
        OR (status <> 'PUBLISHED' AND published_at IS NULL)
    )
);

CREATE INDEX realtime_outbox_pending_idx
    ON realtime_outbox_events (next_attempt_at, created_at, id)
    WHERE status = 'PENDING';

CREATE INDEX realtime_outbox_expired_lock_idx
    ON realtime_outbox_events (locked_until, created_at, id)
    WHERE status = 'PROCESSING';

CREATE INDEX realtime_outbox_tenant_created_idx
    ON realtime_outbox_events (tenant_id, created_at DESC);
