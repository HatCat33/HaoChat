CREATE TABLE rtc_meeting_policies (
    tenant_id UUID PRIMARY KEY REFERENCES tenants(id) ON DELETE CASCADE,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    max_participants INTEGER NOT NULL DEFAULT 50,
    member_video_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    screen_share_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    recording_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT rtc_meeting_policy_updater_fk FOREIGN KEY (tenant_id, updated_by) REFERENCES users(tenant_id,id),
    CONSTRAINT rtc_meeting_policy_capacity_ck CHECK (max_participants BETWEEN 2 AND 500)
);
INSERT INTO rtc_meeting_policies (tenant_id,updated_by)
SELECT t.id, MIN(u.id::text)::uuid FROM tenants t JOIN users u ON u.tenant_id=t.id GROUP BY t.id;

CREATE TABLE rtc_meetings (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    group_id UUID NOT NULL,
    created_by UUID NOT NULL,
    title VARCHAR(160) NOT NULL,
    state VARCHAR(16) NOT NULL DEFAULT 'LOBBY',
    locked BOOLEAN NOT NULL DEFAULT FALSE,
    capacity INTEGER NOT NULL,
    version BIGINT NOT NULL DEFAULT 1,
    last_event_sequence BIGINT NOT NULL DEFAULT 1,
    recording_state VARCHAR(16) NOT NULL DEFAULT 'DISABLED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT rtc_meetings_tenant_id_id_uk UNIQUE (tenant_id,id),
    CONSTRAINT rtc_meetings_group_fk FOREIGN KEY (tenant_id,group_id) REFERENCES group_chats(tenant_id,id),
    CONSTRAINT rtc_meetings_creator_fk FOREIGN KEY (tenant_id,created_by) REFERENCES users(tenant_id,id),
    CONSTRAINT rtc_meetings_state_ck CHECK (state IN ('LOBBY','ACTIVE','ENDED')),
    CONSTRAINT rtc_meetings_capacity_ck CHECK (capacity BETWEEN 2 AND 500),
    CONSTRAINT rtc_meetings_version_ck CHECK (version>0 AND last_event_sequence>0),
    CONSTRAINT rtc_meetings_recording_ck CHECK (recording_state IN ('DISABLED','AUTHORIZED','RECORDING','STOPPED')),
    CONSTRAINT rtc_meetings_end_ck CHECK ((state='ENDED' AND ended_at IS NOT NULL) OR (state<>'ENDED' AND ended_at IS NULL))
);

CREATE TABLE rtc_meeting_participants (
    tenant_id UUID NOT NULL,
    meeting_id UUID NOT NULL,
    user_id UUID NOT NULL,
    role VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    active_device_id UUID,
    microphone_muted BOOLEAN NOT NULL DEFAULT TRUE,
    speaking_allowed BOOLEAN NOT NULL DEFAULT TRUE,
    camera_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    screen_sharing BOOLEAN NOT NULL DEFAULT FALSE,
    version BIGINT NOT NULL DEFAULT 1,
    invited_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    joined_at TIMESTAMPTZ,
    left_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (meeting_id,user_id),
    CONSTRAINT rtc_meeting_participant_meeting_fk FOREIGN KEY (tenant_id,meeting_id)
        REFERENCES rtc_meetings(tenant_id,id) ON DELETE CASCADE,
    CONSTRAINT rtc_meeting_participant_user_fk FOREIGN KEY (tenant_id,user_id) REFERENCES users(tenant_id,id),
    CONSTRAINT rtc_meeting_participant_device_fk FOREIGN KEY (tenant_id,active_device_id)
        REFERENCES account_devices(tenant_id,id),
    CONSTRAINT rtc_meeting_participant_role_ck CHECK (role IN ('HOST','CO_HOST','MEMBER')),
    CONSTRAINT rtc_meeting_participant_status_ck CHECK (status IN ('INVITED','JOINED','LEFT','REMOVED')),
    CONSTRAINT rtc_meeting_participant_version_ck CHECK (version>0)
);
CREATE UNIQUE INDEX rtc_meeting_one_host_idx ON rtc_meeting_participants(meeting_id) WHERE role='HOST';

CREATE TABLE rtc_meeting_commands (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    meeting_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    actor_device_id UUID NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    command_type VARCHAR(40) NOT NULL,
    expected_version BIGINT,
    resulting_version BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT rtc_meeting_commands_meeting_fk FOREIGN KEY (tenant_id,meeting_id)
        REFERENCES rtc_meetings(tenant_id,id) ON DELETE CASCADE,
    CONSTRAINT rtc_meeting_commands_actor_fk FOREIGN KEY (tenant_id,actor_user_id) REFERENCES users(tenant_id,id),
    CONSTRAINT rtc_meeting_commands_device_fk FOREIGN KEY (tenant_id,actor_device_id) REFERENCES account_devices(tenant_id,id),
    CONSTRAINT rtc_meeting_commands_idem_uk UNIQUE (tenant_id,actor_user_id,idempotency_key)
);

CREATE TABLE rtc_meeting_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    meeting_id UUID NOT NULL,
    sequence BIGINT NOT NULL,
    meeting_version BIGINT NOT NULL,
    event_type VARCHAR(60) NOT NULL,
    actor_user_id UUID,
    payload_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    request_id VARCHAR(100),
    CONSTRAINT rtc_meeting_events_meeting_fk FOREIGN KEY (tenant_id,meeting_id)
        REFERENCES rtc_meetings(tenant_id,id) ON DELETE CASCADE,
    CONSTRAINT rtc_meeting_events_actor_fk FOREIGN KEY (tenant_id,actor_user_id) REFERENCES users(tenant_id,id),
    CONSTRAINT rtc_meeting_events_sequence_uk UNIQUE (meeting_id,sequence)
);

CREATE TABLE rtc_meeting_media_sessions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    meeting_id UUID NOT NULL,
    user_id UUID NOT NULL,
    device_id UUID NOT NULL,
    media_kind VARCHAR(16) NOT NULL,
    state VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    adapter_name VARCHAR(80) NOT NULL,
    connection_reference VARCHAR(160),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMPTZ,
    CONSTRAINT rtc_meeting_media_meeting_fk FOREIGN KEY (tenant_id,meeting_id)
        REFERENCES rtc_meetings(tenant_id,id) ON DELETE CASCADE,
    CONSTRAINT rtc_meeting_media_user_fk FOREIGN KEY (tenant_id,user_id) REFERENCES users(tenant_id,id),
    CONSTRAINT rtc_meeting_media_device_fk FOREIGN KEY (tenant_id,device_id) REFERENCES account_devices(tenant_id,id),
    CONSTRAINT rtc_meeting_media_kind_ck CHECK (media_kind IN ('AUDIO','VIDEO','SCREEN')),
    CONSTRAINT rtc_meeting_media_state_ck CHECK (state IN ('PENDING','ACTIVE','RECONNECTING','ENDED','FAILED'))
);
CREATE UNIQUE INDEX rtc_meeting_active_device_media_idx ON rtc_meeting_media_sessions(meeting_id,user_id)
    WHERE state IN ('PENDING','ACTIVE','RECONNECTING');
CREATE INDEX rtc_meetings_group_active_idx ON rtc_meetings(tenant_id,group_id,created_at DESC) WHERE state<>'ENDED';
CREATE INDEX rtc_meeting_events_sync_idx ON rtc_meeting_events(tenant_id,meeting_id,sequence);
