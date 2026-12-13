CREATE TABLE core.accounts (
    username text PRIMARY KEY,
    role text NOT NULL CHECK (role IN ('citizen', 'family'))
);
INSERT INTO core.accounts VALUES ('citizen','citizen'), ('citizen2','citizen'),
    ('family','family'), ('family2','family'), ('family3','family'), ('family4','family');

-- Legacy imports and unpaired Telegram conversations stay outside browser accounts.
ALTER TABLE core.conversations ADD COLUMN owner_name text REFERENCES core.accounts;
CREATE TABLE core.contacts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    citizen text NOT NULL REFERENCES core.accounts,
    family text NOT NULL REFERENCES core.accounts,
    state text NOT NULL CHECK (state IN ('pending','active','revoked'))
);
CREATE UNIQUE INDEX current_contact ON core.contacts(citizen,family) WHERE state <> 'revoked';

CREATE TABLE core.incidents (
    conversation_id uuid PRIMARY KEY REFERENCES core.conversations,
    summary text NOT NULL,
    created timestamptz NOT NULL DEFAULT now(),
    cooldown_until timestamptz
);
CREATE TABLE core.family_alerts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id uuid NOT NULL REFERENCES core.incidents,
    contact_id uuid NOT NULL REFERENCES core.contacts,
    created timestamptz NOT NULL DEFAULT now(),
    acknowledged boolean NOT NULL DEFAULT false,
    UNIQUE (conversation_id, contact_id)
);
CREATE TABLE core.alert_deliveries (
    alert_id uuid NOT NULL REFERENCES core.family_alerts,
    channel text NOT NULL,
    state text NOT NULL DEFAULT 'queued',
    attempts int NOT NULL DEFAULT 0,
    next_attempt timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (alert_id, channel)
);
CREATE TABLE core.intervention_audit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created timestamptz NOT NULL DEFAULT now(),
    actor text NOT NULL, action text NOT NULL, subject uuid NOT NULL
);
