CREATE TABLE rtc_tenant_policies (
    tenant_id UUID PRIMARY KEY REFERENCES tenants(id) ON DELETE CASCADE,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    media_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    allowed_member_type VARCHAR(20) NOT NULL DEFAULT 'INTERNAL_ONLY',
    max_concurrent_calls INTEGER NOT NULL DEFAULT 20,
    ring_timeout_seconds INTEGER NOT NULL DEFAULT 45,
    reconnect_timeout_seconds INTEGER NOT NULL DEFAULT 20,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT rtc_tenant_policies_updater_fk FOREIGN KEY (tenant_id, updated_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_tenant_policies_allowed_member_ck
        CHECK (allowed_member_type IN ('INTERNAL_ONLY', 'ALL_MEMBERS')),
    CONSTRAINT rtc_tenant_policies_capacity_ck CHECK (max_concurrent_calls BETWEEN 1 AND 1000),
    CONSTRAINT rtc_tenant_policies_ring_timeout_ck CHECK (ring_timeout_seconds BETWEEN 10 AND 120),
    CONSTRAINT rtc_tenant_policies_reconnect_timeout_ck CHECK (reconnect_timeout_seconds BETWEEN 5 AND 120)
);

INSERT INTO rtc_tenant_policies (tenant_id, updated_by)
SELECT t.id, MIN(u.id::text)::uuid
FROM tenants t
JOIN users u ON u.tenant_id = t.id
GROUP BY t.id;

CREATE TABLE rtc_calls (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    conversation_id UUID NOT NULL,
    initiator_user_id UUID NOT NULL,
    callee_user_id UUID NOT NULL,
    initiator_device_id UUID NOT NULL,
    accepted_device_id UUID,
    state VARCHAR(24) NOT NULL,
    end_reason VARCHAR(40),
    version BIGINT NOT NULL DEFAULT 1,
    last_event_sequence BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ringing_at TIMESTAMPTZ,
    accepted_at TIMESTAMPTZ,
    connected_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT rtc_calls_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT rtc_calls_conversation_fk FOREIGN KEY (tenant_id, conversation_id)
        REFERENCES direct_conversations(tenant_id, id),
    CONSTRAINT rtc_calls_initiator_fk FOREIGN KEY (tenant_id, initiator_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_calls_callee_fk FOREIGN KEY (tenant_id, callee_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_calls_initiator_device_fk FOREIGN KEY (tenant_id, initiator_device_id)
        REFERENCES account_devices(tenant_id, id),
    CONSTRAINT rtc_calls_accepted_device_fk FOREIGN KEY (tenant_id, accepted_device_id)
        REFERENCES account_devices(tenant_id, id),
    CONSTRAINT rtc_calls_distinct_users_ck CHECK (initiator_user_id <> callee_user_id),
    CONSTRAINT rtc_calls_state_ck CHECK (state IN (
        'INVITING', 'RINGING', 'CONNECTING', 'CONNECTED', 'RECONNECTING',
        'REJECTED', 'CANCELLED', 'BUSY', 'TIMED_OUT', 'ENDED', 'FAILED')),
    CONSTRAINT rtc_calls_version_ck CHECK (version > 0 AND last_event_sequence > 0),
    CONSTRAINT rtc_calls_expiry_ck CHECK (expires_at > created_at),
    CONSTRAINT rtc_calls_terminal_time_ck CHECK (
        (state IN ('REJECTED', 'CANCELLED', 'BUSY', 'TIMED_OUT', 'ENDED', 'FAILED') AND ended_at IS NOT NULL)
        OR (state NOT IN ('REJECTED', 'CANCELLED', 'BUSY', 'TIMED_OUT', 'ENDED', 'FAILED') AND ended_at IS NULL))
);

CREATE TABLE rtc_call_participants (
    tenant_id UUID NOT NULL,
    call_id UUID NOT NULL,
    user_id UUID NOT NULL,
    role VARCHAR(16) NOT NULL,
    state VARCHAR(24) NOT NULL,
    active_device_id UUID,
    version BIGINT NOT NULL DEFAULT 1,
    joined_at TIMESTAMPTZ,
    left_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (call_id, user_id),
    CONSTRAINT rtc_call_participants_call_fk FOREIGN KEY (tenant_id, call_id)
        REFERENCES rtc_calls(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT rtc_call_participants_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_call_participants_device_fk FOREIGN KEY (tenant_id, active_device_id)
        REFERENCES account_devices(tenant_id, id),
    CONSTRAINT rtc_call_participants_role_ck CHECK (role IN ('CALLER', 'CALLEE')),
    CONSTRAINT rtc_call_participants_state_ck CHECK (state IN (
        'INVITED', 'RINGING', 'JOINING', 'CONNECTED', 'RECONNECTING', 'LEFT', 'REJECTED', 'FAILED')),
    CONSTRAINT rtc_call_participants_version_ck CHECK (version > 0)
);

CREATE TABLE rtc_call_commands (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    call_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    actor_device_id UUID NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    command_type VARCHAR(40) NOT NULL,
    expected_version BIGINT,
    resulting_version BIGINT NOT NULL,
    response_json JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT rtc_call_commands_call_fk FOREIGN KEY (tenant_id, call_id)
        REFERENCES rtc_calls(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT rtc_call_commands_actor_fk FOREIGN KEY (tenant_id, actor_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_call_commands_device_fk FOREIGN KEY (tenant_id, actor_device_id)
        REFERENCES account_devices(tenant_id, id),
    CONSTRAINT rtc_call_commands_idempotency_uk UNIQUE (tenant_id, actor_user_id, idempotency_key),
    CONSTRAINT rtc_call_commands_version_ck CHECK (resulting_version > 0)
);

CREATE TABLE rtc_call_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    call_id UUID NOT NULL,
    sequence BIGINT NOT NULL,
    call_version BIGINT NOT NULL,
    event_type VARCHAR(60) NOT NULL,
    actor_user_id UUID,
    actor_device_id UUID,
    payload_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    request_id VARCHAR(100),
    CONSTRAINT rtc_call_events_call_fk FOREIGN KEY (tenant_id, call_id)
        REFERENCES rtc_calls(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT rtc_call_events_actor_fk FOREIGN KEY (tenant_id, actor_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_call_events_device_fk FOREIGN KEY (tenant_id, actor_device_id)
        REFERENCES account_devices(tenant_id, id),
    CONSTRAINT rtc_call_events_sequence_uk UNIQUE (call_id, sequence),
    CONSTRAINT rtc_call_events_version_ck CHECK (sequence > 0 AND call_version > 0),
    CONSTRAINT rtc_call_events_expiry_ck CHECK (expires_at > occurred_at)
);

CREATE TABLE rtc_signaling_messages (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    call_id UUID NOT NULL,
    sender_user_id UUID NOT NULL,
    sender_device_id UUID NOT NULL,
    target_user_id UUID NOT NULL,
    signal_type VARCHAR(24) NOT NULL,
    signal_sequence BIGINT NOT NULL,
    call_version BIGINT NOT NULL,
    payload_json JSONB NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT rtc_signaling_call_fk FOREIGN KEY (tenant_id, call_id)
        REFERENCES rtc_calls(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT rtc_signaling_sender_fk FOREIGN KEY (tenant_id, sender_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_signaling_sender_device_fk FOREIGN KEY (tenant_id, sender_device_id)
        REFERENCES account_devices(tenant_id, id),
    CONSTRAINT rtc_signaling_target_fk FOREIGN KEY (tenant_id, target_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_signaling_type_ck CHECK (signal_type IN ('OFFER', 'ANSWER', 'ICE_CANDIDATE', 'ICE_COMPLETE')),
    CONSTRAINT rtc_signaling_sequence_uk UNIQUE (call_id, sender_device_id, signal_sequence),
    CONSTRAINT rtc_signaling_idempotency_uk UNIQUE (tenant_id, sender_user_id, idempotency_key),
    CONSTRAINT rtc_signaling_version_ck CHECK (signal_sequence > 0 AND call_version > 0),
    CONSTRAINT rtc_signaling_expiry_ck CHECK (expires_at > created_at),
    CONSTRAINT rtc_signaling_payload_size_ck CHECK (octet_length(payload_json::text) <= 65536)
);

CREATE INDEX rtc_calls_tenant_created_idx ON rtc_calls (tenant_id, created_at DESC);
CREATE INDEX rtc_calls_user_history_idx ON rtc_calls (tenant_id, initiator_user_id, created_at DESC);
CREATE INDEX rtc_calls_callee_history_idx ON rtc_calls (tenant_id, callee_user_id, created_at DESC);
CREATE INDEX rtc_calls_expiry_idx ON rtc_calls (expires_at)
    WHERE state IN ('INVITING', 'RINGING', 'CONNECTING', 'RECONNECTING');
CREATE INDEX rtc_calls_active_participants_idx ON rtc_calls (tenant_id, initiator_user_id, callee_user_id)
    WHERE state IN ('INVITING', 'RINGING', 'CONNECTING', 'CONNECTED', 'RECONNECTING');
CREATE INDEX rtc_call_events_sync_idx ON rtc_call_events (tenant_id, call_id, sequence);
CREATE INDEX rtc_signaling_expiry_idx ON rtc_signaling_messages (expires_at);
