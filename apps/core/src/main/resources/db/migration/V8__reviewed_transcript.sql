ALTER TABLE core.device_signals ADD COLUMN shared_transcript text CHECK (length(shared_transcript) <= 16000);
