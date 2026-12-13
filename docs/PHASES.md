# Satark phase guides

New to the project? Start with the Phase 1 walkthrough. It traces one chat through the browser, Java, Python, PostgreSQL and MinIO, then links to the implementation file by file.

| Guide | What you will learn | Status |
| --- | --- | --- |
| [1 · Conversation Shield](phases/01-conversation-shield.md) | Run a synthetic demo, inspect data, configure providers, trace a request, read the code and reproduce checks | Implemented. [AI lint checkpoint](phases/01-conversation-shield.md#ai-lint-and-ocr-fallback-checkpoint) covers local tests and pending pinned CI verification. Full-stack health after the AI startup fix awaits confirmation. |
| [2 · Intervention](phases/02-intervention.md) | Identity, consented contacts, alerts and the mock payment pause | Implemented in source. Policy and application-source checks passed. Docker, browser and consented device acceptance are pending. |
| [3 · Mobile](phases/03-mobile.md) | Flutter, native Android signals and independent permission switches | Planned |
| [4 · Intelligence and recovery](phases/04-intelligence-recovery.md) | Consented ScamBait, investigator graph and recovery documents | Planned |
| [5 · Productisation](phases/05-productisation.md) | Announced bridge, privacy controls and platform/provider readiness | Planned |
| [6 · Platform engineering](phases/06-platform.md) | Distributed adapters, observability, model evaluation and deployment measurements | Planned |

## Keeping the guides useful

For every change, update the owning guide in the same change. Append what changed, why, the affected files and the verification result. Update the walkthrough, architecture, file map and setup instructions when behavior changes. At a checkpoint record the commands, environment, observed passes/failures and remaining gaps. Distinguish a local unit test, a mocked provider, a user-observed build and a live end-to-end run. For cross-phase work, link the guides to the same change entry.

[Quick start and test commands](../README.md) · [Engineering decisions and versions](DECISIONS.md)
