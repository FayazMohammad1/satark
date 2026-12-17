# Phase 5 · Productisation

**Status:** Planned. This phase prepares Satark for channels and deployments with real operational, privacy and platform requirements.

## Planned operation

The call-bridge flow begins when a user merges a call into a Satark number. The bridge must announce participation with a beep or spoken notice and obtain consent. A telephony provider can then stream the bridged media for transcription. This differs operationally from the Phase 1 upload of an existing synthetic WAV file.

Other planned work includes Play Store permission declarations, disclosures, data deletion, retention jobs, SMS delivery with applicable registration/templates, iOS filtering and caller lookup extensions, more languages, a risk-API pilot and police feed export. Provider, legal and platform reviews are delivery dependencies.

## Where a developer will work

Track the chosen bridge/SMS providers and webhook forms, mobile disclosures and permission configuration, and any core, AI, database, storage lifecycle or Docker changes as they land. The guide must identify which data is collected, its owner, its expiry and how deletion is verified. Document credential names and setup steps without secret values.

## Changes and verification

No Phase 5 code, deployment, schema migration, registration, platform approval or passed tests are recorded. Capture evidence separately for announced consent on a test bridge, deletion across database and objects, approved message templates and supported iOS extensions. Record reviewer or platform decisions only once received.

[Phase index](../PHASES.md)

## Announced in-app calls

Proposed Play Store architecture, pending implementation and platform review. Offer calls placed within Satark using a VoIP or cloud telephony provider such as Twilio Voice, Agora or 100ms. Evaluate app-to-app and PSTN/SIP bridge support for each provider. Announce recording, obtain participant consent and provide a visible stop control before sending media for transcription.

Where available, retain separate participant tracks and session identifiers so the backend can associate each transcript segment with its track. Confirm which participant owns each track and handle transfers, shared devices and conference calls. Track identity alone cannot guarantee who spoke. Route approved speech through transcription, English translation and risk review. Exercise refusal, disconnects, consent withdrawal and media deletion before rollout. Store provider credentials server-side. Platform approval, provider selection, actual calls and costs remain open. See the [current Android checkpoint](03-mobile.md#english-speaker-review-and-session-threads).

### Future production evaluation for Exotel and Twilio

Planning only, December 16. Compare [Exotel streaming](https://support.exotel.com/support/solutions/articles/3000132268-quick-guide-to-get-started-with-exotel-streaming-services) and [Twilio Media Streams](https://www.twilio.com/docs/voice/media-streams) for calls routed through a Satark number or bridge. Neither provider is configured in the [post-call shield](03-mobile.md#post-call-shield). Existing direct SIM and WhatsApp calls remain outside that media path.

Before selecting a provider, verify India routing, number eligibility, identity checks, trial streaming access, cost per minute and data handling. Test an announced, consented bridge with authenticated media delivery, withdrawal and deletion. Prototype separate tracks and rolling 15-second windows with cumulative context. Measure the time to the first useful warning during a long call and check for duplicate family alerts. This design requires provider integration and testing. No trial, credentials, infrastructure, database changes or live scoring were added.
