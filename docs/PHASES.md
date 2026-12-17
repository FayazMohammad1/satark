# Satark phase guides

Resuming work? Read the [current handoff](../PROGRESS.md#resume-here) first.

New to the project? Start with the Phase 1 walkthrough. It traces one chat through the browser, Java, Python, PostgreSQL and MinIO, then links to the implementation file by file.

| Guide | What you will learn | Status |
| --- | --- | --- |
| [1 · Conversation Shield](phases/01-conversation-shield.md) | Run a synthetic demo, inspect data, configure providers, trace a request, read the code and reproduce checks | Implemented. [AI lint checkpoint](phases/01-conversation-shield.md#ai-lint-and-ocr-fallback-checkpoint) covers local tests and pending pinned CI verification. Full-stack health after the AI startup fix awaits confirmation. |
| [2 · Intervention](phases/02-intervention.md) | Identity, consented contacts, alerts and the mock payment pause | [Dashboard redesign](phases/02-intervention.md#dashboard-redesign) live locally. [Web shield icons](phases/02-intervention.md#shared-shield-icons) verified. Eight Chrome tests passed. |
| [3 · Mobile](phases/03-mobile.md) | Context scoring, shared recordings and family updates | [Agreed Android implementation complete](phases/03-mobile.md#phase-3-acceptance-status). [Local CI checks passed](phases/03-mobile.md#phase-3-ci-checkpoint). [Fresh install with shared icons](phases/03-mobile.md#shared-shield-and-first-install) on I2202. Pairing and permissions reset at first install. [Colima startup, APK update and USB health check passed](phases/03-mobile.md#colima-and-usb-launch). Broader device checks remain. iOS upload and push, automatic live call transcription, multi-day memory and offline protection parked. |
| [4 · Intelligence and recovery](phases/04-intelligence-recovery.md) | Consented ScamBait, investigator graph and recovery documents | Planned |
| [5 · Productisation](phases/05-productisation.md) | Announced bridge, privacy controls and platform/provider readiness | [Exotel and Twilio evaluation](phases/05-productisation.md#future-production-evaluation-for-exotel-and-twilio) planned |
| [6 · Platform engineering](phases/06-platform.md) | Distributed adapters, observability, model evaluation and deployment measurements | Planned |

## Keeping the guides useful

For every change, update the owning guide in the same change. Append what changed, why, the affected files and the verification result. Update the walkthrough, architecture, file map and setup instructions when behavior changes. At a checkpoint record the commands, environment, observed passes/failures and remaining gaps. Distinguish a local unit test, a mocked provider, a user-observed build and a live end-to-end run. For cross-phase work, link the guides to the same change entry.

[Quick start and test commands](../README.md) · [Engineering decisions and versions](DECISIONS.md)
