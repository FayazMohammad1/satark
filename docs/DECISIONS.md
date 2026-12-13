# Engineering decisions

## 2026-12-12 · Phase 1

The repository root is the monorepo root. The five Compose services share a private network. Only the web proxy is published, on loopback. Core and AI have separate non-superuser database roles and owned schemas. The bootstrap role installs pgvector. Alembic stores its own version table in the AI schema. Flyway manages the core schema. App containers do not receive the bootstrap credential.

### Dependencies

| Area | Selected versions and compatibility |
| --- | --- |
| Core | Java 25 image, Java 21 source compatibility, Spring Boot 4.2.0 BOM for MVC, Data JPA, JDBC, Flyway, PostgreSQL JDBC, Jackson and Testcontainers. Bucket4j 8.23.0, MinIO Java SDK 9.0.4 with OkHttp JVM 5.5.1 on the compile classpath, Maven Build Helper 3.6.2 and Checkstyle plugin 3.6.0. JUnit BOM 5.14.4 retains the requested Jupiter generation. |
| AI | Python 3.12 image. FastAPI 0.166.0, Pydantic 2.14.4, Uvicorn 0.56.0, HTTPX 0.29.0, SQLAlchemy 2.1.10, psycopg 3.3.10, Alembic 1.20.1, pytest 9.2.0 and Ruff 0.17.7. |
| Web | Node 26, Next.js 16.5.1, React and React DOM 19.3.1, TypeScript 7.0.2, Tailwind CSS and its PostCSS integration 4.3.5, shadcn 4.24.1, Playwright 1.65.2. Node types 26.6.12, React types 19.3.3 and React DOM types 19.3.0. |
| Storage and local media | PostgreSQL 19 with pgvector 1.0.0, MinIO community release `RELEASE.2025-09-07T16-13-09Z` from the [Dappros Docker Hub mirror](https://hub.docker.com/r/dappros/minio), which publishes the existing server release for amd64 and arm64. Debian supplies Tesseract with English and Tamil language packs, eSpeak NG, DejaVu Sans and Pillow. All services build the fixture stage from identical inputs. |

The framework BOM manages JVM transitive versions. Debian and the language images supply their patch releases at build time. The npm and Maven registries were unreachable from the build shell, so resolved transitive versions, image digests and a generated npm lockfile remain unverified. Sources include the [Spring Boot reference](https://docs.spring.io/spring-boot/reference/), [pgvector release and image tags](https://github.com/pgvector/pgvector), [FastAPI releases](https://pypi.org/project/fastapi/), [Next.js versions](https://www.npmjs.com/package/next?activeTab=versions), [Playwright releases](https://www.npmjs.com/package/@playwright/test?activeTab=versions) and [JUnit 5 release notes](https://docs.junit.org/5.14.4/release-notes).

### Perception, scoring and retrieval

English input and Tamil explanations cover the demo language pair. Providers must return one validated label per message in original order. Credentials and the deployed model ID are environment settings. OpenAI and Gemini use structured output. Whisper handles existing audio uploads. Local Tesseract handles approved screenshots when cloud vision is unavailable. Provider documentation covers [structured outputs](https://developers.openai.com/api/docs/guides/structured-outputs), [Gemini structured output](https://ai.google.dev/gemini-api/docs/structured-output) and [Whisper transcription](https://developers.openai.com/api/docs/models/whisper-1).

The no-key baseline uses deterministic phrase matching. The three checked-in cached responses were produced with this baseline. The 36 scam chats recombine scripted turns across the three scenarios, and 20 ordinary chats form a negative set. The expected stages live separately from predictions. This corpus measures demo progression and regressions. Production accuracy and paid-provider accuracy require independent evaluation.

AI embeds synthetic reference scripts with a 128-dimensional hashed bag of words. PostgreSQL orders by cosine distance and returns three examples. This lexical embedding keeps offline retrieval reproducible. A short neutral chat uses the contact stage with zero delta. Core accumulates bounded label deltas. The first isolation following authority adds 7, the first later payment request adds 12, and the score caps at 100. The weight file is `apps/core/src/main/resources/risk.properties`.

### Intake and persistence

Numeric content in message bodies is redacted before storage or sending to the AI service. Recognised export timestamps are retained. Local browser imports redact before submitting. For media, the browser and backend check hashes of synthetic fixtures. Telegram downloads attachments to memory for the hash check, then rejects unknown material before storage, OCR or forwarding to AI. The build generates media from literal scripts without people, accounts or codes. This limits media intake to known synthetic sources. Free-form text is intended for synthetic inputs only.

BlobStore targets S3-compatible storage. Text imports retain the scrubbed source and media imports retain the approved bytes. A failed conversation transaction attempts to remove the new object. Retrieval and scoring operate on normalised message rows. Named schema roles enforce ownership at the database. An internal Postgres GraphRepository reads co-occurrences from stored labels; the later graph tables and dashboard are deferred.

### Delivery and retries

The generated Java internal client carries the originating request ID. Structured request logs omit message bodies and credentials. In-process Bucket4j buckets limit core requests by immediate peer IP. Behind the single web proxy this is a shared demo quota. The Phase 1 evaluator, demo cache and negative corpus require no credentials.

One core instance serialises analysis by conversation stripe. Each score and label commits before EventPublisher sends a prefix snapshot. Retry resumes at the persisted frame count and completed analyses return the stored result. Reconnecting subscribers receive the complete latest snapshot. The web timeline reveals committed frames progressively so fast offline analysis remains readable. Each Telegram update keeps its conversation and reply receipt. A crash after Telegram accepts a reply and before the receipt commits can duplicate the reply.

CacheStore, RateLimiter, EventPublisher, BlobStore, GraphRepository, LlmProvider, SpeechToText and Notifier have local or directly connected Phase 1 adapters. Telegram replies are the only notification use. Intervention thresholds, delivery to trusted contacts, payment flows and device permissions belong to later phases.
