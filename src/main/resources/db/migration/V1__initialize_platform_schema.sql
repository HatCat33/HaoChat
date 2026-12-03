CREATE TABLE platform_schema_version (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    component VARCHAR(100) NOT NULL UNIQUE,
    initialized_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO platform_schema_version (component) VALUES ('haochat-server');
