# Satark engineering handoff

## Resume here

**December 17, 2026 · Fresh install on I2202.** [Shared shield and first-install steps](docs/phases/03-mobile.md#shared-shield-and-first-install) and [web icons](docs/phases/02-intervention.md#shared-shield-icons) are local changes on top of 40c5bb7. The user confirmed the earlier shortcut fix worked. The latest install was intentionally left signed out and unpaired with monitoring off, caller ID unassigned and permissions reset. USB health returned HTTP 200. Before testing monitoring, let the user complete the new-user flow. Never repeat the clean install for a normal update. Passed 18 Flutter, 39 Android unit, seven Android device and eight Chrome tests. Verify live overlays and notification styling after permission setup. iOS icon assets generated, iOS runtime untested.

1. Use the current workspace or extract `tar -xzf satark-phase3-source.tar.gz` in an empty directory and open the satark folder. The snapshot includes the latest local changes and preserves the generated Dart client symlink. Use the latest main branch when cloning. Check the working tree before editing and preserve subsequent changes. Read AGENTS.md, README.md, [phase index](docs/PHASES.md), [Phase 3 status](docs/phases/03-mobile.md#phase-3-acceptance-status) and [family summary](docs/phases/02-intervention.md#whatsapp-chat-summary).
2. Use Docker Compose v2. On the existing machine check health first. On a fresh host create a private root .env from .env.example and configure RISK_PROVIDER, RISK_MODEL and RISK_API_KEY for Gemini, plus SARVAM_API_KEY for speech. Keep real secrets out of chat and version control. Follow [setup](README.md#configure-optional-integrations). Existing volumes, device credentials, APKs and provider keys are outside the snapshot. A new stack needs new demo contact acceptance and phone pairing. Avoid resetting the original data.
3. Start from the repository root. Use [Node 26 web checks](docs/phases/02-intervention.md#whatsapp-chat-summary) and [Flutter 3.44.9 / Dart 3.12.2 Android commands](docs/phases/03-mobile.md#build-and-verify-stage-31). On a fresh Flutter checkout build once before calling Gradle directly so Flutter prepares its wrapper. The USB APK points to loopback. Reapply reverse after USB reconnect. Use -s SERIAL instead of -d if multiple phones are attached.

```sh
docker compose --env-file .env -f infra/compose/docker-compose.yml ps
# Start a new stack or bring up missing services when needed
docker compose --env-file .env -f infra/compose/docker-compose.yml up -d --build --wait
curl -fsS http://127.0.0.1:3000/api/health
adb devices -l
adb -d reverse tcp:3000 tcp:3000
```

**Suggested opening prompt for the next coding session**

> Read AGENTS.md, README.md, PROGRESS.md under Resume here, docs/PHASES.md and the latest Phase 3 shortcut launch and Phase 2 dashboard redesign checkpoints. Inspect the current code and Git status before changes. The Android build is installed on I2202. The user confirmed the updated shield worked well. Review outstanding device checks, verify server and USB connectivity, and close the remaining Android acceptance checklist with observed results. Preserve the one-summary family dashboard and consented, text-only Gemini scoring. Park iOS upload and push, automatic live call transcription, multi-day memory and offline protection. Explain the Phase 4 plan before starting it. Update the checkpoint after changes.

## Historical checkpoints

**Earlier checkpoint** · December 17. [WhatsApp bubble identification](docs/phases/03-mobile.md#whatsapp-bubble-identification) installed on I2202. The later 10/100 trial submitted six screen turns. The first matched window, actual repeats, keyboard masking and redacted identity claims now have regression coverage. 55 tests passed, USB HTTP 200 and monitoring active. Separate synthetic Gemini checks scored 90 and 0. Next verify the live input bar, left/right labels, counts, warning and linked family thread.

**Earlier checkpoint** · December 17. [Missed chat messages](docs/phases/03-mobile.md#live-chat-shield-missed-messages) updated on I2202. 51 tests passed including the on-phone synthetic scoring-input check. USB HTTP 200, monitoring active. Retest the real WhatsApp flow with the new scan, header and submission counters. The earlier trial recorded only notification evidence, scoring 10/100. No live cloud decision was verified in this fix.

**Earlier checkpoint** · December 17. [Live Chat Shield conversation review](docs/phases/03-mobile.md#live-chat-shield-conversation-review) installed on I2202. 72 tests passed including synthetic English and Hindi on the device, plus the family smoke test. Foreground monitoring and USB health 200 verified. Next run the [updated phone checklist](docs/phases/03-mobile.md#check-the-updated-phone) for real layout, number matching, opt-in Gemini and family delivery. Measure battery usage. No live private chat was accessed in verification. E and L remain parked.

**Earlier checkpoint** · December 17. [Stage 3.1 Live Chat Shield](docs/phases/03-mobile.md#stage-31-live-chat-shield-screen-test) installed and running on I2202. 16 Flutter tests, 23 Android unit tests and one real-device synthetic OCR test passed. USB HTTP 200 and monitoring verified. Next [run the controlled WhatsApp test](docs/phases/03-mobile.md#run-a-controlled-test) with single-app consent. Verify both visible messages before Stage 3.2 speaker direction and scrolling deduplication. No OCR data sent to AI or family.

**Earlier checkpoint** · December 17. [Phase 3 protection](docs/phases/03-mobile.md#december-17-mobile-protection) A, B, C, D, F, I and K installed on I2202. 66 tests and one demo feedback smoke test passed. Fixed foreground service recovery after updating, verified active monitoring and USB HTTP 200. [Family callbacks](docs/phases/02-intervention.md#citizen-callback-requests) deployed locally. Next run the [phone acceptance checklist](docs/phases/03-mobile.md#acceptance-checklist), including the Android banner, voice, real notification visibility and prior shield tests. No live threat feed or provider retest this round. E and L remain parked. No other roadmap items added.

**Earlier checkpoint** · December 16. [Remembered recording folder and drag dismissal](docs/phases/03-mobile.md#recording-folder-and-dismissal) installed on I2202. 30 mobile tests passed. USB health 200. Test two calls for folder reuse and a third for dismissal. Google Phone private storage remains inaccessible through the picker.

**Earlier checkpoint** · December 16. [Post-call shield and picker](docs/phases/03-mobile.md#post-call-shield) installed on I2202. USB health 200 and 32 tests passed. [Left-aligned family activity](docs/phases/02-intervention.md#left-aligned-family-activity) deployed locally. Enable the shield and test an answered unsaved cellular call, picker visibility and consented end-to-end scoring. [Exotel and Twilio](docs/phases/05-productisation.md#future-production-evaluation-for-exotel-and-twilio) remain future work.

**Earlier checkpoint** · December 16. [Context scoring and shared recording review](docs/phases/03-mobile.md#contextual-protection-and-shared-recordings) installed and launched on I2202. USB health 200. 53 tests passed, plus synthetic live family delivery and emulator multipart checks. Test real dialer sharing and call milestones next. The app does not stream call audio.

**Earlier checkpoint** · December 15. [Partial mute and empty speech](docs/phases/03-mobile.md#muted-cellular-call-and-saved-recording-fallback) confirmed on I2202. Local audio quality checks and a saved recording shortcut passed 19 mobile tests.

**Earlier checkpoint** · December 15. [Developer call diagnostics](docs/phases/03-mobile.md#developer-call-diagnostics) installed and launched on I2202. Forty-two automated checks passed. A synthetic private preview scored 0/100 without family delivery. Gemini intermittently returned 503. Retest real speaker coverage and the stop trigger with distinct phrases. The app scores a single completed clip. [Native recording test](docs/phases/03-mobile.md#native-recording-visibility-test) found no changes in shared audio during sampling.

**First session back:** Read the [repository instructions](AGENTS.md), run the baseline below, then run the [Phase 2 two-account exercise](docs/phases/02-intervention.md#run-the-two-account-demo). The [Phase 1 file map](docs/phases/01-conversation-shield.md#file-by-file-reading-map) explains every implementation file. The [decision log](docs/DECISIONS.md) records versions and trade-offs.

## Phase 1 — completed implementation

### Trace one conversation

1. **Import.** Next.js offers three demo chats, paste and file intake. Its generated TypeScript client sends a JSON upload through the same-origin web proxy to Spring Boot. Core validates the size and kind, preserves recognised export timestamps and scrubs digits from message bodies. Binary intake requires an approved synthetic fixture hash.
2. **Normalise and persist.** Core calls FastAPI using the generated Java internal client. AI parses text/WhatsApp TXT, reads screenshots with configured vision or Tesseract, and transcribes approved WAV files with Whisper. Core puts the scrubbed text or approved bytes in S3-compatible storage, then saves ordered messages and a conversation ID in PostgreSQL. If the database insert fails, core attempts to remove the object.
3. **Label.** AI first checks a fingerprint against the three cached demos. On a miss it retrieves three reference scripts using pgvector cosine distance on 128-dimensional hashed word vectors. Gemini or OpenAI can use these examples for structured output. The default offline mode uses phrase rules. Each label contains a message ID, stage, tactics, bounded risk delta, entities and explanations in English and Tamil.
4. **Decide.** Core validates label count and order and computes a score for every prefix. Deltas are 0–30. Authority followed by isolation earns 7 bonus points, and a subsequent payment request earns 12 more. Each bonus applies once. The total caps at 100. Warnings and family delivery belong to Phase 2.
5. **Publish.** Core commits each turn before publishing a snapshot through an in-process event publisher. SSE (server-sent events) delivers the score and frames to the browser. A reconnect receives the latest persisted snapshot. A completed analysis can be reopened by ID. Telegram uses the same import and analysis flow and replies to the originating chat with a verdict and link.

### Implementation inventory

Paths and symbols below are the places to debug or extend. The linked file map also covers individual generated clients, build files and tests.

| Area | Files created or updated in Phase 1 | Responsibility |
| --- | --- | --- |
| Foundation | `README.md`, `AGENTS.md`, `.env.example`, `.gitignore`, `.dockerignore`, `.github/workflows/ci.yml`, `infra/compose/{docker-compose.yml,init.sh}`, and one Dockerfile per app | Local startup, contributor rules, first-volume bootstrap, image builds, health checks and CI. `docs/PHASES.md`, `docs/phases/` and `docs/DECISIONS.md` hold the phase histories and dependency choices. |
| Contracts and vocabulary | `packages/contracts/{public.json,internal.json,generate.py}`, eight modules under `generated/` within that directory, `packages/taxonomy/{stages,tactics}.json` | OpenAPI first, then regenerate Java, Python, TypeScript and Dart clients. Five stages progress through contact, authority, fear/reward, isolation and payment request. |
| Java application | `apps/core/src/main/java/satark/`: `App.java`, `ConversationApi.java`, `Conversations.java`, `Intake.java`, `Storage.java`, `Scorer.java`, `EventPublisher.java`, `RequestFilter.java`, `Telegram.java`, `GraphRepository.java` | `Conversations.create` handles import, `analyze` commits frames and `snapshot` reconstructs state. `Scorer.scores` is pure Java. Storage uses a BlobStore interface. The filter applies Bucket4j limits and request IDs. The internal graph lookup reads entity co-occurrences from saved labels. |
| Python application | `apps/ai/shield/`: `service.py`, `models.py`, `normalize.py`, `retrieval.py`, `providers.py`, `offline.py`, `logs.py`, `__init__.py` | `normalize` and `parse` produce ordered messages. `retrieve` selects examples. `classify` is the offline baseline. `validate_labels` checks provider output. CacheStore, LlmProvider and SpeechToText isolate integrations. |
| Browser | `apps/web/app/page.tsx`, `layout.tsx` and `style.css` under `app/`, `components/button.tsx`, `proxy.ts`, `app/proxy.ts`, API/health/webhook route handlers | Upload, risk meter, ordered timeline, Tamil selector and reconnect. The root proxy handles landing-page request IDs. The app proxy forwards allowed HTTP requests and SSE to core. |
| Data and build configuration | Core `pom.xml`, `checkstyle.xml`, `src/main/resources/`; AI `requirements.txt`, `alembic.ini`, `migrations/`, `logging.json`; web `package.json`, TypeScript, PostCSS and Playwright configs | Java 25 image with Java 21 source, Spring Boot 4.2.0, Python 3.12 image with FastAPI, Node 26 with Next.js 16.5.1. Core uses JDBC transactions for this flow. |
| Fixtures and checks | `eval/{chats.json,demo-cache.json,run_eval.py,cache_demos.py,media/build.sh}`; `apps/ai/tests/`, `apps/core/src/test/java/satark/`, `apps/web/tests/shield.spec.ts` | Synthetic corpus, cached baseline labels, fresh evaluation, candidate cache generation, reproducible PNG/WAV fixtures, unit/integration/browser tests. |

### API and storage contracts

| Caller → owner | Current operations |
| --- | --- |
| Web → core | `POST /api/conversations/import` takes `kind` and `content` and returns an ID. `POST /api/conversations/{id}/analyze` returns status, score, stage and frames. `GET /api/conversations/{id}/stream` emits complete snapshots and closes on completion. `GET /api/health` checks core. |
| Telegram → web → core | `POST /webhooks/telegram` checks the Telegram secret header and update receipt before processing. |
| Core → AI | `POST /internal/normalize` returns messages. `POST /internal/label` returns one ordered label per message. `GET /internal/health` checks AI. Web also serves its own `GET /health`. |

One Postgres 19 instance has two separately owned schemas. Core’s **Flyway V1** creates `core.conversations` (UUID, channel, blob key, score, stage, status), `core.messages` (conversation ID + ordinal primary key, unique per-conversation message ID, text, timestamp, label and score), and `core.telegram_updates` (update ID, conversation ID and reply flag). V1 accepts only upload and Telegram channels and has no conversation owner column. AI’s **Alembic 001** creates `ai.scam_patterns` and seeds five scripts and embeddings. MinIO stores bytes at `imports/<conversation-id>`. Each service writes only to its own schema. [Core migration](apps/core/src/main/resources/db/migration/V1__conversation_shield.sql) · [AI migration](apps/ai/migrations/versions/001_patterns.py)

### Operations, fixes and edge cases

- Compose exposes only web on `127.0.0.1:3000`. Inside the network, web reaches `core:8080`, core reaches `ai:8000` and `minio:9000`, and both backends reach `db:5432`. Named volumes retain rows and objects across rebuilds. Initial role creation runs on a fresh database volume.
- The three text demos and local screenshot OCR work without provider credentials after the image build. New cloud analyses require `LLM_PROVIDER`, `LLM_MODEL` and `LLM_API_KEY`. Whisper requires its own key or the configured OpenAI key. Telegram requires a token, a separate webhook secret and a reachable HTTPS origin. Keep real values outside the repo. [Configuration reference](docs/phases/01-conversation-shield.md#configuration-and-third-parties)
- Numeric redaction is deliberately broad. Unknown speaker names are treated as the counterparty. Re-encoding a reviewed screenshot changes its hash, so Telegram users should send the original as a document. Treat all input as synthetic demo data.
- Phase 1 originally used unowned conversation URLs. Phase 2 requires the owner session and isolates legacy rows. The immediate-peer IP limiter shares a quota behind the web proxy. Locks and event subscriptions are local to one core process. A crash after Telegram accepts a reply but before its receipt commits can duplicate it.
- Three startup/build fixes matter on a fresh machine: Compose uses the Dappros mirror of the pinned MinIO release; core declares OkHttp JVM 5.5.1 and uses MinIO’s `data(byte[], int)` builder; AI uses `SATARK_DATA=/data` before evaluating the source-tree fallback. The AI Dockerfile now imports the app at build time to catch the shallow `/srv/shield` path regression.

### Verification to carry forward

| Evidence | Recorded result |
| --- | --- |
| Offline evaluation, bypassing the cache | 36 synthetic scam chats and 20 normal chats. 232/232 stages matched, including 5/5 in each named demo. All 20 normal chats stayed at zero. Each cached demo’s Java score sequence was 0 → 12 → 28 → 53 → 90. Production and paid-provider accuracy are unmeasured. |
| Local tests | 11 Python tests passed, including mocked providers. Ten Java scorer, intake and demo tests passed with locally available JUnit libraries. Generated-client drift, Compose configuration and local application TypeScript checks passed. |
| Developer’s Docker run | All three application images built, MinIO started and Postgres became healthy. AI exited during import. The subsequent path fix passed a local reproduction and health-handler check. Core packaging skipped tests. |
| Still open | Confirm post-fix Compose health, full Maven verify (including Testcontainers and Telegram tests), five Playwright cases, hosted CI, and real Telegram/cloud/Whisper calls. Record the environment and observed result for each. |

Baseline commands from the project root, with Docker running and host dependencies installed per the [README](README.md#development-and-verification):

```sh
docker compose -f infra/compose/docker-compose.yml up --build -d --wait
docker compose -f infra/compose/docker-compose.yml ps --all
curl -fsS http://localhost:3000/api/health
python3 packages/contracts/generate.py --check
python3 -m pytest -q apps/ai
python3 eval/run_eval.py
mvn -f apps/core/pom.xml verify
(cd apps/web && npm install && npx playwright install chromium && npm test)
```

If startup fails, inspect `docker compose -f infra/compose/docker-compose.yml logs --tail 100 ai core web` and preserve the named volumes. Choose **Digital arrest** in the web demo to check the score sequence and Tamil explanations.

## Phase 2 — implemented, awaiting runtime acceptance

- Implemented the public contract, regenerated clients, core sessions, owned conversations and V2 schema migration.
- Implemented consented contacts, ordered warnings, durable incidents, deduplicated family alerts, acknowledgement and provider retries.
- Added the family dashboard and mock UPI check with speech, payee verification, a call link and a persistent ten-minute pause.
- Passed the contract and Compose checks, nine Java policy/scorer tests, three web session proxy tests, a cached application TypeScript check and 12 AI regression tests. Docker socket access and dependency resolution blocked full-stack verification.
- Next run Maven, Compose and Playwright on the Docker host, then measure a consented second-phone delivery. The [Phase 2 handoff](docs/phases/02-intervention.md) lists commands, account setup, files, provider settings and remaining acceptance checks.

## Phase 3 — mobile and Android automatic mode

See the [current status and remaining scope](docs/phases/03-mobile.md#phase-3-acceptance-status).

- [x] Add owner-bound device pairing, generated clients, signal ingestion and core migrations.
- [x] Deliver Android manual review, permission controls, automatic signals, model scoring, citizen warnings, family dashboard and sideloaded debug APK with widget and native tests.
- [x] Verify a user-observed WhatsApp screen review and simplify the dashboard to one summary per eligible alert.
- [ ] Complete the remaining physical Android acceptance checks and record end-to-end results.
- [x] Deploy five-second snapshot comparison and improved bubble reading. Park iOS upload/push, automatic live call transcription, multi-day memory and offline protection.

## Phase 4 — ScamBait, intelligence graph and recovery

- [ ] Extend public and internal specs for bait start/step, graph lookup and recovery build. Add consent, bait-session, entity/link and recovery-case migrations in the owning schema. This phase can proceed independently of mobile.
- [ ] Implement LangGraph consent, engage, stall, extract, guardrail and exit nodes. Analyse each incoming synthetic reply. Filter sensitive strings, addresses and threats; prevent real-data disclosure, OTP exchange or money movement. Use a second model as the simulated scammer.
- [ ] Extend the Postgres GraphRepository and build the authorised police/bank dashboard with search, clusters and a force graph. Seed synthetic co-occurrences and test graph queries.
- [ ] Build the timeline, evidence bundle, prefilled complaint, bank dispute letter and 1930 script. Render PDFs with WeasyPrint, store artifacts through S3 and return scoped, expiring links.
- [ ] Exercise denied consent and blocked responses, verify the recovery documents, then run the three-minute demo through two new synthetic mule IDs linked to six prior reports. [Phase 4 guide](docs/phases/04-intelligence-recovery.md)

## Phase 5 — productisation

- [ ] Design and test a user-merged call bridge with an audible announcement and explicit consent before transcription. Record consent and review telephony, retention and legal requirements.
- [ ] Prepare Play permissions declarations, privacy policy, in-app disclosures, deletion flows and retention jobs across database and objects. Verify deletion with synthetic records.
- [ ] Implement registered SMS channels and templates, including applicable DLT setup. Add iOS Message Filter and Live Caller ID Lookup extensions and evaluate additional languages.
- [ ] Define a bank/UPI risk-API pilot and police feed export. Complete privacy, security and legal reviews for bridge and bait use, and record actual provider/platform approvals. [Phase 5 guide](docs/phases/05-productisation.md)

## Phase 6 — platform engineering and scale

- [ ] Record single-instance baselines. Replace adapters one at a time, documenting latency, correctness, cost and rollback after each change.
- [ ] **Redis:** distributed rate limits, reputation and LLM caches, temporary bait/cooldown state, alert deduplication and SSE fan-out. Test limits and reconnect across instances.
- [ ] **Kafka:** Compose KRaft profile, transactional outbox and topics `signals.raw`, `messages.analyzed`, `entities.extracted`, `alerts.requested`, `audit.events`. Implement idempotent consumers, retries and dead letters; measure lag and replay after interruption.
- [ ] **Neo4j:** sync a rebuildable read model from extracted entities. Keep PostgreSQL authoritative. Benchmark components, two-hop neighbours, shortest paths and communities behind GraphRepository.
- [ ] **Observability:** propagate OpenTelemetry traces across mobile, web, core and AI; integrate Prometheus, Loki, Tempo and Grafana. Track score p95, alert delivery, LLM cost/latency, consumer lag and rate-limit rejections.
- [ ] **On-device ML:** train on synthetic/labelled data, export to ONNX Runtime Mobile or LiteRT, integrate Kotlin prescreening and compare precision, recall, device latency and avoided server calls.
- [ ] **AWS:** Terraform for ECS Fargate, RDS with pgvector, S3, ElastiCache, Secrets Manager and CloudWatch. Decide MSK versus single-instance Kafka from measured cost. Load-test with k6 and document recovery. [Phase 6 guide](docs/phases/06-platform.md)

At each checkpoint update the owning phase guide, the [phase index](docs/PHASES.md) and this handoff with changed files, actual test results, remaining blockers and the next entry point.
