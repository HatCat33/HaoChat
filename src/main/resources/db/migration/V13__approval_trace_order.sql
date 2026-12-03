ALTER TABLE approval_instances ADD COLUMN trace_sequence INTEGER NOT NULL DEFAULT 0;
ALTER TABLE approval_traces ADD COLUMN sequence INTEGER;

WITH ordered AS (
    SELECT id, row_number() OVER (PARTITION BY tenant_id, instance_id ORDER BY created_at, id) AS sequence
    FROM approval_traces
)
UPDATE approval_traces trace
SET sequence = ordered.sequence
FROM ordered
WHERE trace.id = ordered.id;

ALTER TABLE approval_traces ALTER COLUMN sequence SET NOT NULL;
ALTER TABLE approval_traces ADD CONSTRAINT approval_traces_instance_sequence_uk
    UNIQUE (tenant_id, instance_id, sequence);

UPDATE approval_instances instance
SET trace_sequence = latest.sequence
FROM (
    SELECT tenant_id, instance_id, MAX(sequence) AS sequence
    FROM approval_traces
    GROUP BY tenant_id, instance_id
) latest
WHERE instance.tenant_id = latest.tenant_id AND instance.id = latest.instance_id;

DROP INDEX approval_traces_instance_idx;
CREATE INDEX approval_traces_instance_idx ON approval_traces (tenant_id, instance_id, sequence);
