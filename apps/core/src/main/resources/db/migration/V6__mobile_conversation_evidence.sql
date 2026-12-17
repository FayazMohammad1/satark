ALTER TABLE core.device_signals
    ADD COLUMN sender_ref uuid,
    ADD COLUMN cues text NOT NULL DEFAULT '',
    ADD COLUMN episode_sender uuid,
    ADD COLUMN warned boolean NOT NULL DEFAULT false,
    ADD COLUMN reason text NOT NULL DEFAULT 'No conversation evidence recorded.';
CREATE INDEX device_signals_sender_history ON core.device_signals(device_id, sender_ref, observed_at)
    WHERE sender_ref IS NOT NULL;
