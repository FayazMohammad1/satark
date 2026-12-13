# Phase 1 · Conversation Shield

**Start here if you are new to Satark.** A user imports a synthetic conversation and sees when the sender claims authority, applies pressure, encourages secrecy or asks for money. Each turn has an explanation in English and Tamil. The demo works with no provider key for text. The three application images built on the developer’s Mac. A successful full-stack run after the AI startup fix is still awaiting confirmation.

## First ten minutes

For the current checkout, sign in as **citizen** with **citizen-demo** before choosing a conversation. Phase 2 isolates pre-upgrade imports and unpaired Telegram transcripts. [Current account and ownership walkthrough](02-intervention.md)

1. From the directory containing `README.md`, start Docker Desktop and run the command below. The first build downloads packages and images.
2. When Compose reports ready, open [the local web app](http://localhost:3000). Select **Digital arrest** and **Analyse conversation**. The expected scores are **0 → 12 → 28 → 53 → 90**. Switch to **தமிழ்** for the Tamil explanations.
3. Reload the conversation URL. Core reads the saved messages and scores from PostgreSQL. Try pasting a new synthetic conversation to exercise analysis outside the demo cache.
4. To stop the stack and keep local data, run `docker compose -f infra/compose/docker-compose.yml down`.

```sh
docker compose -f infra/compose/docker-compose.yml up --build -d --wait
docker compose -f infra/compose/docker-compose.yml ps --all
```

## High-level design

```mermaid
flowchart LR
  Browser -->|HTTP requests| Web[Next.js web]
  Web -->|Proxy| Core[Java core]
  Core -->|SSE score snapshots via web| Browser
  Telegram -->|Webhook via web| Core
  Core -->|Normalise and label| AI[Python AI]
  Core -->|Conversation rows| CP[(Postgres core schema)]
  Core -->|Upload bytes| S3[(MinIO)]
  AI -->|Similar scripts| AP[(Postgres ai schema)]
  AI -->|Optional model calls| Providers[Gemini / OpenAI / Whisper]
```

PostgreSQL runs as **one container**. A schema is a named set of tables inside a database. Each service logs in with a role that owns its schema. MinIO is a separate S3-compatible object store for file bytes. SSE means *server-sent events*. The browser keeps an HTTP connection open while core sends updated scores.

## Follow one chat through the code

1. **Choose and import.** The page builds an upload request and the generated TypeScript client posts it to `/api/conversations/import`. The web proxy forwards it to core. Core’s request filter assigns or forwards a request ID and applies its in-memory rate limit.
2. **Clean and normalise.** Core redacts digits in message bodies, preserves recognised export timestamps and checks binary uploads against reviewed fixture hashes. Its generated Java client calls AI’s `/internal/normalize`. Pasted text and WhatsApp exports become ordered message records. Screenshots go through configured vision or local Tesseract OCR (reading text from images). Whisper transcribes approved audio.
3. **Save.** Core writes the scrubbed text or approved binary into MinIO, then inserts the conversation and ordered messages into PostgreSQL. The returned conversation ID connects the object, the rows, the stream and the shareable demo URL.
4. **Label.** The browser opens `/api/conversations/{id}/stream` and posts to `/api/conversations/{id}/analyze`. Core calls `/internal/label`. Exact demos use cached labels. On a cache miss, AI retrieves the three closest synthetic scripts using pgvector. A configured provider receives these examples and the messages. The default offline classifier uses local phrase rules. Each label carries its stage, tactics, risk increment and explanations.
5. **Score.** Java sums increments in message order. In the digital-arrest demo, authority contributes 12 and fear contributes 16. Isolation contributes 18 plus a 7-point ordered-stage bonus. The payment request contributes 25 plus a 12-point bonus. Each bonus applies once and the total caps at 100.
6. **Display and recover.** Core commits each labelled turn and publishes a snapshot. The UI reveals the committed frames in sequence. A reconnect reads the latest saved snapshot. A repeated analysis call can return a completed analysis or resume at its saved frame count.
7. **Telegram entry point.** A forwarded synthetic message reaches `/webhooks/telegram` through web. Core checks the webhook secret, looks up the update receipt, imports and analyses the chat, then replies with a verdict. Phase 2 keeps unpaired Telegram transcripts outside browser accounts. Telegram may recompress photos, so send the reviewed PNG as a document to preserve its hash.

## Database and Docker operations

| Where | Owner | What you can inspect |
| --- | --- | --- |
| `core.conversations` | Core | Import channel, object key, current stage, status and cumulative score per conversation. |
| `core.messages` | Core | Message order within a conversation, scrubbed text, sender, timestamp, label and score at that turn. |
| `core.telegram_updates` | Core | Telegram update ID, conversation ID and reply receipt for retries. |
| `ai.scam_patterns` | AI | Five synthetic reference scripts with 128-dimensional vectors for similarity search. |
| S3 bucket (local default `satark`) | Core’s storage adapter | Imported objects under `imports/<conversation-id>`. The conversation row holds the key. |

Compose publishes web on loopback port 3000. Containers reach core at `core:8080`, AI at `ai:8000`, PostgreSQL at `db:5432` and MinIO at `minio:9000`. On a new database volume, the bootstrap script creates roles and schemas and installs pgvector. AI runs Alembic migrations before Uvicorn serves FastAPI. Core runs Flyway migrations when Spring Boot starts. Compose waits for AI and database health before starting core, and for core health before starting web.

From the repository root, these commands show the first failing service, test web and proxied core health, and inspect only the stage and score of stored synthetic messages:

```sh
docker compose -f infra/compose/docker-compose.yml logs --tail 100 ai core web
curl -fsS http://localhost:3000/health
curl -fsS http://localhost:3000/api/health
docker compose -f infra/compose/docker-compose.yml exec db psql -U postgres -d satark -c 'SELECT conversation_id, ordinal, stage, score FROM core.messages ORDER BY conversation_id, ordinal;'
```

The named volumes `db` and `objects` hold persistent data. Rebuilding an image picks up source changes. An exited AI container still has logs. If core and web show **Created**, investigate the failed dependency first. Removing volumes deletes local conversations and uploads.

## Configuration and third parties

Use synthetic data. Keep actual credentials in the local environment or an ignored `.env`. The checked-in example lists variable names. Copying it is optional for the default demo.

| Setting | When it matters |
| --- | --- |
| `POSTGRES_PASSWORD`, `CORE_PASSWORD`, `AI_PASSWORD` | Compose has development defaults. The role-creation script runs on first database initialisation. Changing a variable later also requires updating the corresponding database role password. |
| `DATABASE_URL` | Optional SQLAlchemy URL for AI. Compose constructs the default for the AI-owned schema. Core separately receives Spring JDBC URL, user and password settings. |
| `S3_ENDPOINT`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY` | Configure core’s S3 client. Compose supplies a local MinIO endpoint, bucket and development credentials. |
| `AI_URL`, `CORE_URL` | Core calls AI over the private network. Web’s proxy defaults to the core service address. |
| `LLM_PROVIDER`, `LLM_MODEL`, `LLM_API_KEY` | `offline` is the default. Choose `openai` or `gemini` with a compatible model and key to label new synthetic chats or use cloud vision. Live requests can incur charges. |
| `WHISPER_API_KEY` | Needed for approved WAV uploads unless the configured OpenAI key supplies it. The input is an uploaded recording. |
| `TELEGRAM_BOT_TOKEN`, `TELEGRAM_WEBHOOK_SECRET`, `PUBLIC_WEB_URL` | Enable bot replies and authenticate inbound webhooks. The public HTTPS origin now also selects secure session cookies. Register the reachable HTTPS webhook and matching secret with Telegram. |
| `SATARK_DATA` | The AI image sets this to `/data` for cached responses and the fixture manifest. Host development falls back to the repository’s `eval` directory. |

For exact dependency versions, host installation commands and the Telegram setup sequence, see the [decision log](../DECISIONS.md) and [developer setup](../../README.md#development-and-verification).

## What changed in this phase

| Change | Why it matters | Verification evidence |
| --- | --- | --- |
| Added Compose, role bootstrap, service images, API contracts, generated clients, taxonomy and CI | Establishes the five-service demo and the shared message format. | Compose configuration and generated-client drift checks passed. |
| Added normalisers, retrieval, provider adapters, demo cache, synthetic corpus and evaluator | Lets a newcomer exercise the same chat without credentials and compare predictions to expected stages. | Python tests and offline evaluation passed. |
| Added core import, storage, scoring, rate limiting, logging, SSE, web timeline and Telegram intake | Connects an uploaded chat to a persistent, explainable score. | Java unit evidence below. Browser and real Telegram verification remain open. |
| Switched the unavailable upstream MinIO image to the Dappros mirror of the pinned release | Restored the storage container pull for the demo. | Developer’s Compose output showed MinIO started. |
| Added `okhttp-jvm:5.5.1` and used MinIO’s `data(byte[], int)` upload builder | Fixed missing OkHttp classes and the Java `int` versus `Long` compiler error. | Developer’s Docker build packaged core successfully with tests skipped. |
| Made the repository-path fallback lazy and added an app-import check to the AI image build | Uvicorn had crashed on `parents[3]` under `/srv/shield` while evaluating the fallback. | Reproduced the exception locally, then verified import and the health handler with the container path. Post-fix Compose startup still needs confirmation. |
| Added six phase guides, a phase index and a contributor update rule | Gives new contributors a walkthrough and preserves the history of subsequent changes. | File inventory and local documentation links checked. |

## Tests and what has passed

Run from the repository root. The [README](../../README.md#development-and-verification) includes the dependency installation steps. A successful image build is separate from a test run.

| Check | Command | Recorded result |
| --- | --- | --- |
| AI suite | `python3.11 -m pytest -q apps/ai` | 11 passed locally. Provider network responses are mocked. |
| Offline stage evaluation | `python3.11 eval/run_eval.py` | 232/232 message stages matched. Each of three demos scored 5/5. All 20 normal chats had zero risk increments. Uses fresh predictions on the templated corpus. |
| Contract drift and Compose syntax | `python3.11 packages/contracts/generate.py --check` and `docker compose -f infra/compose/docker-compose.yml config -q` | Both passed locally. |
| Java unit tests | `mvn -f apps/core/pom.xml -Dtest=ScorerTest,IntakeTest,DemoScoreTest test` | 10 tests previously passed with locally cached JUnit libraries and a standalone launcher. This is the reproducible Maven command. |
| Full core checks | `mvn -f apps/core/pom.xml verify` | Includes Checkstyle, Telegram tests and a PostgreSQL Testcontainers test. Full run pending. |
| Web checks | `npm --prefix apps/web run lint` and `(cd apps/web && npx playwright install chromium && npm test)` | Application source type-checked locally with cached tools. Web image built on the developer’s Mac. The five browser tests require a healthy stack and remain unverified. |
| CI and live integrations | See the workflow and integration settings below. | A green hosted CI run and real Telegram, cloud labelling, cloud vision and Whisper round-trips have yet to be recorded. |

## File-by-file reading map

Paths in each table are relative to its heading. Follow the links to open the implementation.

### Repository root

| File | Responsibility |
| --- | --- |
| [README.md](../../README.md) | Quick start, local development commands and optional integration setup. |
| [AGENTS.md](../../AGENTS.md) | Contributor rules for code, tests and maintaining these phase guides. |
| [.env.example](../../.env.example) | Optional environment settings and placeholders for later integrations. |
| [.gitignore](../../.gitignore) | Excludes local secrets, IDE metadata, build output and caches from Git. |
| [.dockerignore](../../.dockerignore) | Keeps credentials, caches and local build artifacts out of image build contexts. |
| [.github/workflows/ci.yml](../../.github/workflows/ci.yml) | Runs contract checks, Python lint/tests/eval, Maven verify, web type checks, Compose and Playwright. |
| [docs/DECISIONS.md](../../docs/DECISIONS.md) | Dependency versions, architecture trade-offs and adapter choices. |
| [docs/PHASES.md](../../docs/PHASES.md) | Index of all six guides and the current checkpoint. |

### infra/compose

| File | Responsibility |
| --- | --- |
| [docker-compose.yml](../../infra/compose/docker-compose.yml) | Defines the five services, image builds, credentials, network addresses, volumes and startup order. |
| [init.sh](../../infra/compose/init.sh) | Runs on a fresh PostgreSQL volume to install vector support and create the two roles and owned schemas. |

### packages/contracts

| File | Responsibility |
| --- | --- |
| [public.json](../../packages/contracts/public.json) | OpenAPI specification for browser-facing conversation import, analysis, SSE, core health and Telegram intake. |
| [internal.json](../../packages/contracts/internal.json) | OpenAPI specification for AI normalisation, labelling and health. Core is its client. |
| [generate.py](../../packages/contracts/generate.py) | Reads both specs and emits client transport methods for four languages. The check mode detects stale generated files. |
| [generated/typescript/public.ts](../../packages/contracts/generated/typescript/public.ts) | Browser client used by the page for imports, analysis and the SSE connection. |
| [generated/typescript/internal.ts](../../packages/contracts/generated/typescript/internal.ts) | TypeScript client for the internal AI contract. |
| [generated/java/satark/client/InternalApi.java](../../packages/contracts/generated/java/satark/client/InternalApi.java) | Spring RestClient wrapper used by core to call AI. |
| [generated/java/satark/client/PublicApi.java](../../packages/contracts/generated/java/satark/client/PublicApi.java) | Java client for the public core contract. |
| [generated/python/internal_api.py](../../packages/contracts/generated/python/internal_api.py) | HTTPX client for AI endpoints. |
| [generated/python/public_api.py](../../packages/contracts/generated/python/public_api.py) | HTTPX client for core endpoints. |
| [generated/dart/internal_api.dart](../../packages/contracts/generated/dart/internal_api.dart) | Dart transport for the internal contract. |
| [generated/dart/public_api.dart](../../packages/contracts/generated/dart/public_api.dart) | Dart transport for core endpoints, available to a future mobile client. |

### packages/taxonomy

| File | Responsibility |
| --- | --- |
| [stages.json](../../packages/taxonomy/stages.json) | Versioned list of the five stages from contact to payment request. |
| [tactics.json](../../packages/taxonomy/tactics.json) | Versioned list of behaviours such as urgency, fear and secrecy. |

### apps/ai

| File | Responsibility |
| --- | --- |
| [Dockerfile](../../apps/ai/Dockerfile) | Builds approved media, installs OCR and Python dependencies, checks the app import, runs Alembic, then starts Uvicorn. |
| [requirements.txt](../../apps/ai/requirements.txt) | Pins runtime and test dependencies for the Python service. |
| [alembic.ini](../../apps/ai/alembic.ini) | Points Alembic to the migration directory and sets its module search path. |
| [migrations/env.py](../../apps/ai/migrations/env.py) | Connects Alembic to the AI database role and places its version table in the AI schema. |
| [migrations/versions/001_patterns.py](../../apps/ai/migrations/versions/001_patterns.py) | Creates the vector table and inserts the five reference scripts with their embeddings. |
| [logging.json](../../apps/ai/logging.json) | Connects Uvicorn and Python logging to the JSON formatter. |
| [shield/__init__.py](../../apps/ai/shield/__init__.py) | Marks the shield directory as an importable Python package. |
| [shield/logs.py](../../apps/ai/shield/logs.py) | Formats log records and includes request ID, path and status when supplied. |
| [shield/models.py](../../apps/ai/shield/models.py) | Validates uploads, messages, labels, tactics and entities. Defines provider interfaces and digit redaction. |
| [shield/normalize.py](../../apps/ai/shield/normalize.py) | Finds fixture data, parses exported or pasted messages, validates media hashes and invokes OCR or transcription. |
| [shield/retrieval.py](../../apps/ai/shield/retrieval.py) | Builds repeatable word vectors, manages the database engine and queries the closest scripts. |
| [shield/offline.py](../../apps/ai/shield/offline.py) | Maps phrases to stage, tactics, risk increments and bilingual explanations for no-key analysis. |
| [shield/providers.py](../../apps/ai/shield/providers.py) | Builds prompts and structured-output requests, implements Gemini/OpenAI vision and labels, and calls Whisper. |
| [shield/service.py](../../apps/ai/shield/service.py) | FastAPI routes, request logging, demo-cache lookup, retrieval and validation of label order and output. |
| [tests/test_contract.py](../../apps/ai/tests/test_contract.py) | Checks that the stage/tactic vocabulary agrees across both API specs, JSON taxonomy and Python models. |
| [tests/test_providers.py](../../apps/ai/tests/test_providers.py) | Checks both provider payloads with mocked HTTP and tests splitting transcribed sentences. |
| [tests/test_shield.py](../../apps/ai/tests/test_shield.py) | Covers exports, masking, neutral messages, demo cache, validation, retrieval input, vectors and media rejection. |

### apps/core

| File | Responsibility |
| --- | --- |
| [Dockerfile](../../apps/core/Dockerfile) | Builds the fixture manifest, packages the Java service with Maven, then runs the JAR with a health check. |
| [pom.xml](../../apps/core/pom.xml) | Declares Java dependencies, adds generated Java sources and configures packaging, tests and Checkstyle. |
| [checkstyle.xml](../../apps/core/checkstyle.xml) | Defines the Java source checks run during Maven verification. |
| [src/main/resources/application.properties](../../apps/core/src/main/resources/application.properties) | Spring settings for migrations, JPA, structured logs, virtual threads and risk configuration. |
| [src/main/resources/risk.properties](../../apps/core/src/main/resources/risk.properties) | Values for ordered isolation and payment bonuses and maximum score. |
| [src/main/resources/db/migration/V1__conversation_shield.sql](../../apps/core/src/main/resources/db/migration/V1__conversation_shield.sql) | Flyway migration defining conversation, message and Telegram receipt tables and constraints. |

### apps/core/src/main/java/satark

| File | Responsibility |
| --- | --- |
| [App.java](../../apps/core/src/main/java/satark/App.java) | Spring Boot entry point. Configures the internal AI client, timeouts and request-ID forwarding. |
| [RequestFilter.java](../../apps/core/src/main/java/satark/RequestFilter.java) | Adds a request ID, limits upload size and applies per-peer in-memory request buckets before controllers run. |
| [ConversationApi.java](../../apps/core/src/main/java/satark/ConversationApi.java) | Public controller for import, analysis, health and SSE subscription, delivery and cleanup. |
| [Intake.java](../../apps/core/src/main/java/satark/Intake.java) | Validates upload kinds and sizes, scrubs text, checks media digests and supplies storage bytes. |
| [Conversations.java](../../apps/core/src/main/java/satark/Conversations.java) | Orchestrates AI calls, blob writes, database transactions, retries, scoring and event publication. |
| [Scorer.java](../../apps/core/src/main/java/satark/Scorer.java) | Pure Java logic that turns an ordered list of stage/delta pairs into cumulative scores. |
| [EventPublisher.java](../../apps/core/src/main/java/satark/EventPublisher.java) | Defines the event interface and its in-process implementation for SSE subscribers. |
| [Storage.java](../../apps/core/src/main/java/satark/Storage.java) | Defines BlobStore and its MinIO adapter. Creates the bucket as needed and puts or removes upload objects. |
| [Telegram.java](../../apps/core/src/main/java/satark/Telegram.java) | Checks the webhook secret, retrieves attachments, tracks update receipts and sends the verdict and link. |
| [GraphRepository.java](../../apps/core/src/main/java/satark/GraphRepository.java) | Internal SQL lookup of entities observed in the same conversation. The public graph dashboard belongs to Phase 4. |

### apps/core/src/test/java/satark

| File | Responsibility |
| --- | --- |
| [DatabaseTest.java](../../apps/core/src/test/java/satark/DatabaseTest.java) | Runs Flyway on a temporary PostgreSQL container and checks message uniqueness. |
| [DemoScoreTest.java](../../apps/core/src/test/java/satark/DemoScoreTest.java) | Loads the saved demo labels and actual risk configuration, then checks each expected score sequence. |
| [IntakeTest.java](../../apps/core/src/test/java/satark/IntakeTest.java) | Checks timestamp preservation, mixed-script digit masking and repeated scrubbing. |
| [ScorerTest.java](../../apps/core/src/test/java/satark/ScorerTest.java) | Exercises empty and neutral inputs, stage ordering, one-time bonuses, invalid values and score cap. |
| [TelegramTest.java](../../apps/core/src/test/java/satark/TelegramTest.java) | Checks webhook rejection and handling of a retried update using mocks. |

### apps/web

| File | Responsibility |
| --- | --- |
| [Dockerfile](../../apps/web/Dockerfile) | Builds the Next.js app, includes reviewed media samples and their manifest, then starts the production server. |
| [package.json](../../apps/web/package.json) | Web dependencies and dev, build, start, type-check and Playwright commands. |
| [tsconfig.json](../../apps/web/tsconfig.json) | Strict TypeScript settings and source discovery. |
| [next-env.d.ts](../../apps/web/next-env.d.ts) | Makes Next.js framework declarations available to TypeScript. |
| [postcss.config.mjs](../../apps/web/postcss.config.mjs) | Enables the Tailwind PostCSS plugin for the CSS build. |
| [proxy.ts](../../apps/web/proxy.ts) | Next.js request hook for the landing page that attaches a request ID and logs the request. |
| [app/proxy.ts](../../apps/web/app/proxy.ts) | Server-side HTTP forwarder used by API routes. Limits request bodies and passes through SSE and correlation headers. |
| [app/layout.tsx](../../apps/web/app/layout.tsx) | Shared HTML layout, page metadata and global stylesheet import. |
| [app/page.tsx](../../apps/web/app/page.tsx) | Demo picker, paste/upload controls, local scrubbing and media checks, generated API calls, live meter and language selector. |
| [app/style.css](../../apps/web/app/style.css) | Visual styles for the source panel, risk meter, stage timeline and mobile layout. |
| [app/api/[...path]/route.ts](../../apps/web/app/api/%5B...path%5D/route.ts) | Validates allowed public API paths and forwards them to core. |
| [app/health/route.ts](../../apps/web/app/health/route.ts) | Web process health endpoint with a request ID. |
| [app/webhooks/telegram/route.ts](../../apps/web/app/webhooks/telegram/route.ts) | Forwards the inbound Telegram webhook to core. |
| [components/button.tsx](../../apps/web/components/button.tsx) | Shared native button wrapper for the interface. |
| [playwright.config.ts](../../apps/web/playwright.config.ts) | Points browser tests to the running local web app and sets the timeout. |
| [tests/shield.spec.ts](../../apps/web/tests/shield.spec.ts) | Tests the three demos, Tamil explanations, reload, SSE reconnect and reviewed screenshot OCR. |

### eval

| File | Responsibility |
| --- | --- |
| [chats.json](../../eval/chats.json) | 36 synthetic scam chats and 20 ordinary chats with expected per-message stages. |
| [demo-cache.json](../../eval/demo-cache.json) | Stored baseline labels for exact demo transcripts. AI checks a fingerprint before using a cached response. |
| [run_eval.py](../../eval/run_eval.py) | Runs fresh predictions and compares them against expected stages. Reports per-stage and per-demo results. |
| [cache_demos.py](../../eval/cache_demos.py) | Generates candidate cached demo responses from a configured live provider for review. |
| [media/build.sh](../../eval/media/build.sh) | Uses eSpeak NG and Pillow to create synthetic WAV/PNG files and computes the approved hash manifest. |

### AI lint and OCR fallback checkpoint

The Phase 1 push stopped at Ruff before pytest or evaluation ran. The AI migration, tests and eval scripts now use the import order reported by CI and omit stale lint directives. The parser and offline classifier use explicit regex flags, and the parser builds each message with a dictionary literal. The AI service still returns its generic 503 response for unexpected dependency failures. If provider OCR fails, the normalizer logs a fixed warning before trying Tesseract. The warning omits the provider exception and uploaded content.

From the repository root on Python 3.12, run `pip install -r apps/ai/requirements.txt && ruff check apps/ai eval && python -m pytest apps/ai && python eval/run_eval.py`. The pinned install was blocked locally by package availability, so the Ruff 0.17.7 result awaits CI. With cached dependencies on Python 3.12.16, pytest passed all 12 tests. The new mocked OCR test failed against the previous code at the missing warning and passed after the change. Offline evaluation matched 232/232 stages and scored all 20 normal chats at zero. `python packages/contracts/generate.py --check` also passed.
