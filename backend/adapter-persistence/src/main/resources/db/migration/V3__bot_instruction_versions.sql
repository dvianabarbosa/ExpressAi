CREATE TABLE bot_instruction_versions (
    id text PRIMARY KEY,
    bot_id text NOT NULL REFERENCES bots(id) ON DELETE CASCADE,
    body text NOT NULL,
    source text NOT NULL CHECK (source IN ('OWNER', 'MANAGER', 'RESTORE')),
    created_at timestamptz NOT NULL,
    -- IDs are opaque. Preserve insertion order on a timestamp tie.
    ordinal bigint GENERATED ALWAYS AS IDENTITY
);

CREATE INDEX idx_bot_instruction_versions_recent
    ON bot_instruction_versions (bot_id, created_at DESC, ordinal DESC);
