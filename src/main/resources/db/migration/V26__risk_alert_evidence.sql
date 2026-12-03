CREATE TABLE risk_alert_evidence (
    alert_id UUID NOT NULL REFERENCES risk_alerts(id),
    event_id UUID NOT NULL REFERENCES audit_events(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (alert_id, event_id)
);

INSERT INTO risk_alert_evidence (alert_id, event_id)
SELECT id, evidence_event_id FROM risk_alerts WHERE evidence_event_id IS NOT NULL
ON CONFLICT DO NOTHING;

CREATE INDEX risk_alert_evidence_event_idx ON risk_alert_evidence (event_id);
