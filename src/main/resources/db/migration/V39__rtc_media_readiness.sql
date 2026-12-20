ALTER TABLE rtc_tenant_policies
    ADD COLUMN audio_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN video_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN quality_telemetry_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN weak_network_audio_first BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN max_concurrent_video_calls INTEGER NOT NULL DEFAULT 5,
    ADD CONSTRAINT rtc_tenant_policies_video_capacity_ck
        CHECK (max_concurrent_video_calls BETWEEN 1 AND 200);

ALTER TABLE rtc_calls
    ADD COLUMN media_kind VARCHAR(12) NOT NULL DEFAULT 'AUDIO',
    ADD CONSTRAINT rtc_calls_media_kind_ck CHECK (media_kind IN ('AUDIO', 'VIDEO'));

CREATE TABLE rtc_quality_samples (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    call_id UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    actor_device_id UUID NOT NULL,
    idempotency_key VARCHAR(120) NOT NULL,
    phase VARCHAR(24) NOT NULL,
    network_type VARCHAR(20) NOT NULL,
    quality_level VARCHAR(16) NOT NULL,
    rtt_ms INTEGER,
    jitter_ms INTEGER,
    packet_loss_percent NUMERIC(5,2),
    bitrate_kbps INTEGER,
    frame_rate INTEGER,
    degradation_reason VARCHAR(40),
    failure_code VARCHAR(60),
    sampled_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT rtc_quality_samples_call_fk FOREIGN KEY (tenant_id, call_id)
        REFERENCES rtc_calls(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT rtc_quality_samples_actor_fk FOREIGN KEY (tenant_id, actor_user_id)
        REFERENCES users(tenant_id, id),
    CONSTRAINT rtc_quality_samples_device_fk FOREIGN KEY (tenant_id, actor_device_id)
        REFERENCES account_devices(tenant_id, id),
    CONSTRAINT rtc_quality_samples_idempotency_uk UNIQUE (tenant_id, actor_user_id, idempotency_key),
    CONSTRAINT rtc_quality_samples_phase_ck CHECK (phase IN
        ('CONNECTING','CONNECTED','RECONNECTING','ENDED','FAILED')),
    CONSTRAINT rtc_quality_samples_network_ck CHECK (network_type IN
        ('WIFI','CELLULAR','ETHERNET','VPN','OFFLINE','UNKNOWN')),
    CONSTRAINT rtc_quality_samples_level_ck CHECK (quality_level IN
        ('GOOD','FAIR','POOR','CRITICAL','UNKNOWN')),
    CONSTRAINT rtc_quality_samples_rtt_ck CHECK (rtt_ms IS NULL OR rtt_ms BETWEEN 0 AND 60000),
    CONSTRAINT rtc_quality_samples_jitter_ck CHECK (jitter_ms IS NULL OR jitter_ms BETWEEN 0 AND 60000),
    CONSTRAINT rtc_quality_samples_loss_ck CHECK
        (packet_loss_percent IS NULL OR packet_loss_percent BETWEEN 0 AND 100),
    CONSTRAINT rtc_quality_samples_bitrate_ck CHECK
        (bitrate_kbps IS NULL OR bitrate_kbps BETWEEN 0 AND 1000000),
    CONSTRAINT rtc_quality_samples_fps_ck CHECK (frame_rate IS NULL OR frame_rate BETWEEN 0 AND 240),
    CONSTRAINT rtc_quality_samples_time_ck CHECK
        (sampled_at <= created_at + INTERVAL '5 minutes')
);

CREATE INDEX rtc_calls_tenant_media_active_idx ON rtc_calls (tenant_id, media_kind, created_at DESC)
    WHERE state IN ('INVITING','RINGING','CONNECTING','CONNECTED','RECONNECTING');
CREATE INDEX rtc_quality_samples_call_time_idx ON rtc_quality_samples (tenant_id, call_id, sampled_at DESC);
CREATE INDEX rtc_quality_samples_failure_idx ON rtc_quality_samples (tenant_id, failure_code, sampled_at DESC)
    WHERE failure_code IS NOT NULL;
