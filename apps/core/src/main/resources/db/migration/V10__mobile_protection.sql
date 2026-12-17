ALTER TABLE core.device_signals
    DROP CONSTRAINT device_signals_kind_check,
    ADD CONSTRAINT device_signals_kind_check CHECK (kind IN
        ('unknown_call','call_state','notification_call','notification_event',
         'app_foreground','screen_share','verification_event')),
    ADD COLUMN citizen_feedback text CHECK (citizen_feedback IN ('scam','known','genuine','unsure')),
    ADD COLUMN help_requested_at timestamptz;
