ALTER TABLE core.device_signals
    DROP CONSTRAINT device_signals_kind_check,
    ADD CONSTRAINT device_signals_kind_check CHECK (
        kind IN ('unknown_call', 'call_state', 'notification_call', 'notification_event',
                 'app_foreground', 'screen_share')
    );
