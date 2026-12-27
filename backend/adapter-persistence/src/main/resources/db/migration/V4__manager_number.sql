CREATE TABLE account_manager_links (
    user_id text PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    phone varchar(15) UNIQUE NOT NULL,
    verified_at timestamptz NOT NULL,
    last_inbound_at timestamptz NOT NULL,
    active_bot_id text REFERENCES bots(id) ON DELETE SET NULL,
    held_text text,
    held_at timestamptz
);

CREATE TABLE account_manager_codes (
    user_id text PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    code_hash varchar(64) UNIQUE,
    expires_at timestamptz NOT NULL,
    phone varchar(15),
    token_hash varchar(64) UNIQUE,
    sent_at timestamptz
);
