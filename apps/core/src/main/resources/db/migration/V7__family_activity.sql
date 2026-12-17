ALTER TABLE core.device_signals
    ADD COLUMN activity_note text,
    ADD COLUMN incoming_message boolean NOT NULL DEFAULT false,
    ADD COLUMN episode_id uuid;
CREATE INDEX device_activity ON core.device_signals(device_id, episode_id, observed_at)
    WHERE episode_id IS NOT NULL;
