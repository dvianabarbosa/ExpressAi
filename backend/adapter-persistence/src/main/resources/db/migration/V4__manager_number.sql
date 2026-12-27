CREATE TABLE manager_numbers (
    phone_id text PRIMARY KEY,
    digits varchar(15) NOT NULL,
    waba_id text
);

CREATE TABLE account_manager_links (
    phone_id text NOT NULL,
    user_id text PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    phone varchar(15) UNIQUE NOT NULL,
    verified_at timestamptz NOT NULL,
    last_inbound_at timestamptz NOT NULL,
    active_bot_id text REFERENCES bots(id) ON DELETE SET NULL,
    held_text text,
    held_at timestamptz
);

CREATE TABLE account_manager_codes (
    phone_id text NOT NULL,
    user_id text PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    code_hash varchar(64) UNIQUE,
    expires_at timestamptz NOT NULL,
    phone varchar(15),
    token_hash varchar(64) UNIQUE,
    sent_at timestamptz
);

-- Outlives the link and the account, because Meta replays up to six months of history when a number
-- is connected again. Deleted after a year (JdbcManagerLinks.purge).
CREATE TABLE manager_link_intervals (
    phone_id text NOT NULL,
    phone varchar(15) NOT NULL,
    verified_at timestamptz NOT NULL,
    ended_at timestamptz NOT NULL
);
CREATE INDEX manager_intervals_phone ON manager_link_intervals(phone_id, phone, verified_at, ended_at);

CREATE FUNCTION archive_manager_link() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO manager_link_intervals VALUES
        (OLD.phone_id, OLD.phone, OLD.verified_at, clock_timestamp());
    RETURN OLD;
END;
$$;
CREATE TRIGGER archive_manager_link AFTER DELETE OR UPDATE OF phone, verified_at
    ON account_manager_links FOR EACH ROW EXECUTE FUNCTION archive_manager_link();

-- Only hashes, never message bodies. A failed claim can only resume on the original link.
CREATE TABLE manager_routes (
    phone_id text NOT NULL,
    message_hash varchar(64) NOT NULL,
    PRIMARY KEY (phone_id, message_hash),
    bot_id text,
    previous_inbound timestamptz,
    retried boolean NOT NULL DEFAULT false,
    flushed boolean NOT NULL DEFAULT false,
    effect text,
    generation varchar(64),
    prepared boolean NOT NULL DEFAULT false,
    completed boolean NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX manager_routes_created ON manager_routes(created_at);

ALTER TABLE owner_tasks ADD COLUMN report_offset integer NOT NULL DEFAULT 0;

ALTER TABLE one_shot_reminders ADD COLUMN for_owner boolean NOT NULL DEFAULT false;
UPDATE one_shot_reminders r SET for_owner = true
FROM conversations c WHERE c.id = r.conversation_id AND c.kind = 'OWNER_ADMIN';
