CREATE TABLE group_check_ins (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    group_id UUID NOT NULL,
    created_by UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    purpose_notice VARCHAR(500) NOT NULL,
    latitude NUMERIC(9, 6) NOT NULL,
    longitude NUMERIC(9, 6) NOT NULL,
    radius_meters INTEGER NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    closed_by UUID,
    closed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT group_check_ins_status_ck CHECK (status IN ('OPEN','CLOSED')),
    CONSTRAINT group_check_ins_radius_ck CHECK (radius_meters BETWEEN 20 AND 5000),
    CONSTRAINT group_check_ins_time_ck CHECK (ends_at > starts_at),
    CONSTRAINT group_check_ins_latitude_ck CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT group_check_ins_longitude_ck CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT group_check_ins_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT group_check_ins_group_fk FOREIGN KEY (tenant_id, group_id)
        REFERENCES group_chats(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_check_ins_creator_fk FOREIGN KEY (tenant_id, created_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT group_check_ins_closer_fk FOREIGN KEY (tenant_id, closed_by)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE group_check_in_records (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    check_in_id UUID NOT NULL,
    user_id UUID NOT NULL,
    method VARCHAR(20) NOT NULL,
    latitude NUMERIC(9, 6),
    longitude NUMERIC(9, 6),
    accuracy_meters NUMERIC(8, 2),
    distance_meters NUMERIC(10, 2),
    signed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    approved_request_id UUID,
    PRIMARY KEY (tenant_id, check_in_id, user_id),
    CONSTRAINT group_check_in_records_method_ck CHECK (method IN ('LOCATION','MAKEUP')),
    CONSTRAINT group_check_in_records_check_in_fk FOREIGN KEY (tenant_id, check_in_id)
        REFERENCES group_check_ins(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_check_in_records_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE group_check_in_makeup_requests (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    check_in_id UUID NOT NULL,
    requester_user_id UUID NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    decided_by UUID,
    decision_note VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    decided_at TIMESTAMPTZ,
    CONSTRAINT group_check_in_makeup_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT group_check_in_makeup_status_ck CHECK (status IN ('PENDING','APPROVED','REJECTED','CANCELLED')),
    CONSTRAINT group_check_in_makeup_check_in_fk FOREIGN KEY (tenant_id, check_in_id)
        REFERENCES group_check_ins(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_check_in_makeup_requester_fk FOREIGN KEY (tenant_id, requester_user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_check_in_makeup_decider_fk FOREIGN KEY (tenant_id, decided_by)
        REFERENCES users(tenant_id, id)
);

CREATE UNIQUE INDEX group_check_in_makeup_pending_uk
    ON group_check_in_makeup_requests (tenant_id, check_in_id, requester_user_id)
    WHERE status = 'PENDING';

ALTER TABLE group_check_in_records
    ADD CONSTRAINT group_check_in_records_request_fk FOREIGN KEY (tenant_id, approved_request_id)
        REFERENCES group_check_in_makeup_requests(tenant_id, id);

CREATE INDEX group_check_ins_group_idx
    ON group_check_ins (tenant_id, group_id, status, starts_at, ends_at, created_at);
CREATE INDEX group_check_in_records_check_idx
    ON group_check_in_records (tenant_id, check_in_id, signed_at);
CREATE INDEX group_check_in_makeup_pending_idx
    ON group_check_in_makeup_requests (tenant_id, check_in_id, status, created_at);
