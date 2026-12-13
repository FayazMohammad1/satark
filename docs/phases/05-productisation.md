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
