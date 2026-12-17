CREATE TABLE core.mobile_alerts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    device_id uuid NOT NULL REFERENCES core.mobile_devices(id),
    contact_id uuid NOT NULL REFERENCES core.contacts(id),
    signal_id uuid NOT NULL,
    summary text NOT NULL,
    risk_score integer NOT NULL CHECK (risk_score BETWEEN 0 AND 100),
    created_at timestamptz NOT NULL DEFAULT now(),
    acknowledged boolean NOT NULL DEFAULT false,
    UNIQUE(device_id, contact_id, signal_id)
);
