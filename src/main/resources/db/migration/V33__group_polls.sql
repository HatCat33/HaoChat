CREATE TABLE group_polls (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    group_id UUID NOT NULL,
    created_by UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(1000) NOT NULL DEFAULT '',
    poll_type VARCHAR(20) NOT NULL,
    max_choices INTEGER NOT NULL DEFAULT 1,
    anonymous BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    closes_at TIMESTAMPTZ NOT NULL,
    closed_by UUID,
    closed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT group_polls_type_ck CHECK (poll_type IN ('SINGLE','MULTIPLE')),
    CONSTRAINT group_polls_status_ck CHECK (status IN ('OPEN','CLOSED')),
    CONSTRAINT group_polls_choice_ck CHECK (
        (poll_type = 'SINGLE' AND max_choices = 1)
        OR (poll_type = 'MULTIPLE' AND max_choices BETWEEN 1 AND 12)
    ),
    CONSTRAINT group_polls_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT group_polls_group_fk FOREIGN KEY (tenant_id, group_id)
        REFERENCES group_chats(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_polls_creator_fk FOREIGN KEY (tenant_id, created_by)
        REFERENCES users(tenant_id, id),
    CONSTRAINT group_polls_closer_fk FOREIGN KEY (tenant_id, closed_by)
        REFERENCES users(tenant_id, id)
);

CREATE TABLE group_poll_options (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    poll_id UUID NOT NULL,
    label VARCHAR(200) NOT NULL,
    sort_order INTEGER NOT NULL,
    CONSTRAINT group_poll_options_tenant_id_id_uk UNIQUE (tenant_id, id),
    CONSTRAINT group_poll_options_order_uk UNIQUE (tenant_id, poll_id, sort_order),
    CONSTRAINT group_poll_options_label_uk UNIQUE (tenant_id, poll_id, label),
    CONSTRAINT group_poll_options_poll_fk FOREIGN KEY (tenant_id, poll_id)
        REFERENCES group_polls(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE group_poll_votes (
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    poll_id UUID NOT NULL,
    option_id UUID NOT NULL,
    user_id UUID NOT NULL,
    voted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, poll_id, user_id, option_id),
    CONSTRAINT group_poll_votes_poll_fk FOREIGN KEY (tenant_id, poll_id)
        REFERENCES group_polls(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_poll_votes_option_fk FOREIGN KEY (tenant_id, option_id)
        REFERENCES group_poll_options(tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT group_poll_votes_user_fk FOREIGN KEY (tenant_id, user_id)
        REFERENCES users(tenant_id, id) ON DELETE CASCADE
);

CREATE INDEX group_polls_group_idx ON group_polls (tenant_id, group_id, status, closes_at, created_at);
CREATE INDEX group_poll_votes_poll_idx ON group_poll_votes (tenant_id, poll_id, option_id);
