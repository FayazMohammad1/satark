CREATE TABLE core.conversations (
 id uuid PRIMARY KEY, channel text NOT NULL CHECK (channel IN ('telegram','upload')),
 blob_key text NOT NULL, risk_score integer NOT NULL DEFAULT 0 CHECK (risk_score BETWEEN 0 AND 100),
 current_stage text NOT NULL DEFAULT 'contact', status text NOT NULL DEFAULT 'imported',
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE core.messages (
 conversation_id uuid REFERENCES core.conversations ON DELETE CASCADE,
 ordinal integer NOT NULL, message_id text NOT NULL, sender text NOT NULL, text text NOT NULL,
 ts text NOT NULL, stage text, tactics text[], risk_delta integer, label_json text, score integer,
 PRIMARY KEY(conversation_id,ordinal), UNIQUE(conversation_id,message_id)
);
CREATE TABLE core.telegram_updates (
 update_id bigint PRIMARY KEY, conversation_id uuid REFERENCES core.conversations, replied boolean NOT NULL DEFAULT false
);
