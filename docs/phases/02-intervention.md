# Phase 2 · Intervention

**Status:** Planned. Implementation starts after the project owner says “start Phase 2”. The goal is to help someone pause and contact a trusted person when a conversation becomes risky.

## Planned request flow

1. A seeded citizen or family member signs in. Core issues a JWT, a signed token that identifies subsequent requests.
2. A citizen adds trusted contacts with consent. Core will persist the relationships and audit consent changes and alerts in its own schema.
3. Core interprets the score and ordered stages. The brief calls for a user warning above 60, a family alert and armed Pay Pause above 75, and both interventions for a payment request after isolation.
4. A mock UPI app checks the conversation with core. The web pause screen explains the risk, offers a cooling-off period and can speak the warning. A separate family device receives the context summary.

## Where a developer will work

Start with Phase 1’s core scorer, conversation service, notification interface and public contract. Extend the public contract and regenerate clients before changing core and the web dashboards. Flyway owns new core tables. Firebase Cloud Messaging, Telegram and a Twilio or Exotel voice adapter are planned delivery channels. Existing FCM and Twilio entries in the environment example are reserved placeholders. A single EC2 Compose deployment is optional.

## Changes and verification

No Phase 2 implementation files, applied migrations, enabled credentials, Docker changes or passed tests are recorded. On delivery, list each changed file and how to configure each actual provider. The acceptance exercise uses a scripted chat crossing 75, measures time to alert on a second phone and verifies a spoken pause in the mock payment flow. Record unit, consent, retry and browser results separately from actual-device evidence.

[Phase index](../PHASES.md) · [Existing scoring and storage](01-conversation-shield.md)
