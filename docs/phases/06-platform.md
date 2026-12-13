# Phase 6 · Platform engineering and scale

**Status:** Planned. Introduce and measure one adapter at a time so another engineer can reproduce the before-and-after result.

| Planned change | Starting point | What to verify |
| --- | --- | --- |
| Redis | In-process cache, counters and SSE fan-out | Multiple core instances share limits, cooldowns and deduplication. Measure latency and duplicate delivery. |
| Kafka in KRaft mode | In-process events and committed PostgreSQL rows | Transactional outbox, idempotency, retry and dead-letter behavior survive a consumer restart. Measure lag. |
| Neo4j graph read model | PostgreSQL owns entities and links | Compare neighbour, component and shortest-path results and latency with PostgreSQL. Document how to rebuild the read model. |
| OpenTelemetry and monitoring | Structured request IDs in web, core and AI | Follow a single request through traces, logs and metrics. Measure scoring and alert latency. |
| On-device inference | Android rules and synthetic labelled inputs | Compare precision, recall, latency and server request volume on a test device. |
| Managed AWS deployment | Development Compose stack | Terraform provisions the chosen services. Measure k6 load, costs and recovery behavior. Record the Kafka hosting decision. |

## Where a developer will work

Start with the Phase 1 adapter interfaces and the services delivered in intervening phases. Each change entry should identify the actual adapter files, migrations or replication logic, Compose profile, provider settings and rollback procedure. Document PostgreSQL ownership and any read-model lag visible to users. Keep baseline data, test inputs and measurement commands with each reported result.

## Changes and verification

No Phase 6 infrastructure files, services, credentials, deployments, benchmarks or passed tests are recorded. The working Phase 1 Compose stack is the reference for local development. Append measured results when each adapter is delivered.

[Phase index](../PHASES.md)
