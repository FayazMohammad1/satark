ALTER TABLE core.device_signals
    DROP CONSTRAINT device_signals_shared_transcript_check,
    ADD CONSTRAINT device_signals_shared_transcript_check CHECK (length(shared_transcript) <= 160000);
