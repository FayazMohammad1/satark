CREATE TABLE core.mobile_devices (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_name text NOT NULL REFERENCES core.accounts(username),
    label text NOT NULL CHECK (length(label) BETWEEN 1 AND 80),
    token_hash text NOT NULL UNIQUE,
    paired_at timestamptz NOT NULL DEFAULT now(),
    revoked_at timestamptz
);

CREATE TABLE core.device_signals (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    device_id uuid NOT NULL REFERENCES core.mobile_devices(id),
    signal_id uuid NOT NULL,
    kind text NOT NULL CHECK (kind IN ('unknown_call', 'call_state', 'notification_call', 'app_foreground', 'screen_share')),
    source text NOT NULL CHECK (source IN ('call_screening', 'notification_listener', 'usage_access', 'manual')),
    observed_at timestamptz NOT NULL,
    risk_score integer NOT NULL CHECK (risk_score BETWEEN 0 AND 100),
    app_category text NOT NULL DEFAULT 'unknown' CHECK (app_category IN ('unknown', 'messaging', 'payment', 'other')),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(device_id, signal_id)
);
CREATE INDEX device_signals_recent ON core.device_signals(device_id, observed_at DESC);
