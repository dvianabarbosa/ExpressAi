-- Why Meta refused an invitation. A refused one reached nobody, so it does not use the daily budget.
ALTER TABLE manager_invitation_sends
    ADD COLUMN message_hash varchar(64) UNIQUE,
    ADD COLUMN refusal text;

-- A refusal can still arrive for the messages already sent.
UPDATE manager_invitation_sends s SET message_hash=i.message_hash
FROM manager_invitations i WHERE i.id=s.invitation_id AND i.message_hash IS NOT NULL;
