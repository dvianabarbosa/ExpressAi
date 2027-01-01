-- A visitor who typed their phone on the landing page. No account exists until the mailed code is
-- typed in the chat. The send is booked in manager_invitation_sends under the negated id, so the
-- phone's daily budget, refusals and "not me" are the same as for an account's invitation.
CREATE TABLE manager_starts (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    phone varchar(15) UNIQUE NOT NULL,
    state text NOT NULL CHECK (state IN ('WAITING','SENT','EMAIL','CODE')),
    created_at timestamptz NOT NULL,
    sent_at timestamptz,
    phone_id text,
    token_hash varchar(64),
    email varchar(191),
    code_hash varchar(64),
    code_expires_at timestamptz,
    mails integer NOT NULL DEFAULT 0,
    replies integer NOT NULL DEFAULT 0,
    CHECK ((state='WAITING') = (phone_id IS NULL)),
    CHECK ((state='CODE') = (code_hash IS NOT NULL))
);
