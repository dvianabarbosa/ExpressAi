-- Owners' AI provider keys are no longer stored (spec credential-storage, change
-- remove-customer-ai-keys). Every paid AI call uses the instance's own keys.
--
-- The notice table keeps no secret: only who had a key, and for which providers, so each owner
-- gets one email telling them to revoke it in the provider's console. A later migration drops it
-- once every row is notified.
CREATE TABLE ai_key_removal_notices (
    user_id     TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    providers   VARCHAR(64) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    notified_at TIMESTAMPTZ
);

INSERT INTO ai_key_removal_notices (user_id, providers)
    SELECT user_id, string_agg(provider, ',' ORDER BY provider)
    FROM account_ai_keys
    GROUP BY user_id;

DROP TABLE account_ai_keys;

ALTER TABLE users DROP COLUMN platform_ai_grace_until;
