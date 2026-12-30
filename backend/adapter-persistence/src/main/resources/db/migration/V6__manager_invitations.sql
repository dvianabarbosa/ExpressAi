-- Keep the destination only until claim. A new opt-in supersedes the old buttons.
CREATE TABLE manager_invitations (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id text UNIQUE NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    opted_in_at timestamptz NOT NULL,
    phone varchar(15),
    masked_phone text NOT NULL,
    phone_hash varchar(64) NOT NULL,
    state text NOT NULL CHECK (state IN ('WAITING','SENT','FAILED','DECLINED')),
    phone_id text,
    token_hash varchar(64) UNIQUE,
    message_hash varchar(64) UNIQUE,
    expires_at timestamptz,
    CHECK ((state='WAITING') = (phone IS NOT NULL)),
    CHECK ((state='SENT') = (token_hash IS NOT NULL))
);
CREATE INDEX manager_invitation_phone ON manager_invitations(phone_hash);
CREATE INDEX manager_invitation_waiting ON manager_invitations(id) WHERE state='WAITING';

-- Replacing an invitation or deleting an account cannot reset the recipient budget, and the
-- "not me" button of every message sent keeps working.
CREATE TABLE manager_invitation_sends (
    invitation_id bigint PRIMARY KEY,
    user_id text REFERENCES users(id) ON DELETE SET NULL,
    phone_hash varchar(64) NOT NULL,
    phone_id text NOT NULL,
    token_hash varchar(64) UNIQUE NOT NULL,
    opted_in_at timestamptz NOT NULL,
    claimed_at timestamptz NOT NULL
);
CREATE INDEX manager_sends_account ON manager_invitation_sends(user_id, claimed_at);
CREATE INDEX manager_sends_phone ON manager_invitation_sends(phone_hash, claimed_at);

CREATE TABLE manager_invitation_blocks (phone_hash varchar(64) PRIMARY KEY);
CREATE TABLE manager_invitation_hints (
    phone_hash varchar(64) PRIMARY KEY,
    reminded_at timestamptz NOT NULL
);

-- A null name means the legacy link has never been asked. Empty means awaiting the name.
-- The second answer is saved directly on the draft in the same route transaction.
ALTER TABLE account_manager_links
    ADD COLUMN setup_name varchar(100),
    ADD COLUMN setup_language text NOT NULL DEFAULT 'es';
