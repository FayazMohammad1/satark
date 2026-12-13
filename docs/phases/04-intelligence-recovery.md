# Phase 4 · ScamBait, graph and recovery

**Status:** Planned. This phase has three consumers of the same analysed conversation: a consented bait session, an investigator and a person recovering from a loss.

## Planned request flow

1. Core records explicit consent before AI starts a LangGraph session. The consent, engage, stall, extract, guardrail and exit nodes control the persona. Every incoming reply passes through analysis; the outgoing guardrail filters sensitive data and threats.
2. Core will store extracted entities and co-occurrences in its PostgreSQL schema. The police/bank web dashboard queries the graph through core. Phase 1 already has an internal read-only co-occurrence lookup.
3. Recovery Copilot assembles a timeline, evidence, complaint draft, bank letter and 1930 call script. AI will render documents with WeasyPrint and the application will return a link to the stored evidence pack.

## Where a developer will work

Extend both contracts, regenerate clients and document the consent and data boundaries in core, AI and web. Record migrations for bait sessions, entity links and recovery cases, any PDF dependencies added to the AI image, object access settings, model configuration and synthetic seed data. The planned graph uses PostgreSQL. Mobile work can proceed independently.

## Changes and verification

No Phase 4 implementation files, documents, provider configurations, container changes or passed tests are recorded. The checkpoint is a three-minute synthetic demo: the bait persona obtains two synthetic mule identifiers, the dashboard links them to six prior reports, and the recovery pack can be opened. Record evidence for denied consent, filtered output, graph links and generated documents alongside the demo result.

[Phase index](../PHASES.md)
