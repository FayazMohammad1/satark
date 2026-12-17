# Satark · Conversation Shield
Analyse a synthetic conversation for manipulation, message by message, in English and Tamil.

**Continuing on another coding platform?** Start with the [current handoff](PROGRESS.md#resume-here) and [Phase 3 acceptance status](docs/phases/03-mobile.md#phase-3-acceptance-status). The [shared shield and first-install guide](docs/phases/03-mobile.md#shared-shield-and-first-install) covers the latest local changes on top of main.

## How to run and test

### Step 1. Start all five Docker services

Open a terminal in the repository root (`cd ~/Desktop/projects/gfg` on this Mac). Keep the same terminal open for all five steps. Docker Engine with Compose v2 or later runs PostgreSQL, MinIO, Python AI, Java core and the web app. The first build needs internet access.

**On this Mac with Colima and Homebrew**, run the following setup once per terminal session. Skip `colima start` if Colima is already running. The temporary Docker configuration lets the CLI find Homebrew Compose and Buildx without changing your saved Docker settings. If Docker Desktop or your existing Compose setup already works, skip this block.

```sh
colima start
export DOCKER_HOST="unix://$HOME/.colima/default/docker.sock"
export DOCKER_CONFIG="$(mktemp -d)"
printf '%s\n' '{"cliPluginsExtraDirs":["/opt/homebrew/lib/docker/cli-plugins"]}' > "$DOCKER_CONFIG/config.json"
```

Start the stack from the repository root. This Mac uses the root `.env` file. If you use the built-in defaults without that file, omit `--env-file .env` in steps 1 and 5.

```sh
docker compose --env-file .env -f infra/compose/docker-compose.yml up -d --build --wait
```

For web access only, continue to step 4.

### Step 2. Build the latest Android APK

Use Flutter 3.44.9 with Dart 3.12.2, the Android SDK, Android Studio’s bundled JDK and Android platform tools (`adb`). This debug build connects to the Mac through USB. Run the block from the repository root. The parentheses keep the terminal in that directory afterward.

```sh
(
  cd apps/mobile &&
  flutter pub get &&
  flutter build apk --debug --no-pub --dart-define=SATARK_ORIGIN=http://127.0.0.1:3000
)
```

Flutter writes the APK to `apps/mobile/build/app/outputs/flutter-apk/app-debug.apk`.

### Step 3. Install and open Satark on the phone

Enable USB debugging in Android Developer options, connect one phone by USB and unlock it. Run the device check and accept **Allow USB debugging** on the phone. If it shows `unauthorized`, repeat the check after accepting.

```sh
adb devices -l
```

Once the status is `device`, update Satark in place, forward port 3000 and open the app. The `-r` option preserves existing app data.

```sh
adb -d install -r apps/mobile/build/app/outputs/flutter-apk/app-debug.apk
adb -d reverse tcp:3000 tcp:3000
adb -d shell am start -W -n org.satark.satark_mobile/.MainActivity
```

**Keep USB connected** while using the local backend. After reconnecting, run `adb -d reverse tcp:3000 tcp:3000` again. You can skip the build and install when the app has not changed.

### Step 4. Access the application

Open [Satark on the web](http://localhost:3000) or use the app opened in step 3. The default local username is **citizen** and the password is **citizen-demo**. Choose a demo on the web. The default text analyser works offline after the build. For [guided permission setup and requested app warnings](docs/phases/03-mobile.md#guided-access-and-requested-apps), start with **Set up access** after sign-in. With [automatic WhatsApp scoring](docs/phases/03-mobile.md#automatic-whatsapp-scoring), choose **Start sharing and auto-score**. Stopping or reaching 60 seconds submits the matched chat without another tap. For Android pairing, follow the [first-install guide](docs/phases/03-mobile.md#shared-shield-and-first-install).

### Step 5. Check services, run tests and stop the stack

Run these checks from the repository root. The health endpoint should return `{"status":"ok"}` and the USB mapping should show `tcp:3000 tcp:3000`.

```sh
docker compose --env-file .env -f infra/compose/docker-compose.yml ps
curl -fsS http://127.0.0.1:3000/api/health
adb -d reverse --list
(cd apps/mobile && flutter test --no-pub --reporter expanded)
```

Follow the logs with the command below. Press Ctrl+C to stop watching while services keep running.

```sh
docker compose --env-file .env -f infra/compose/docker-compose.yml logs -f
```

When finished, stop the stack while keeping the database and object-store volumes.

```sh
docker compose --env-file .env -f infra/compose/docker-compose.yml down
```

For host prerequisites and exact commands to run the Python, Java and browser tests, see [Development and verification](#development-and-verification).

## High-level status

**Phase 1 is implementation-complete.** Conversation Shield supports synthetic uploads, message-by-message scoring, English and Tamil explanations, and Telegram intake. The offline evaluation matched all 232 expected message stages. Local startup and USB connectivity passed the [December 17 check](docs/phases/03-mobile.md#colima-and-usb-launch). Browser tests and live integrations were outside that check.

- **Phase 2 · Intervention is implemented in the working tree.** Citizen sign-in, owned conversations, Trusted Circle consent, a family inbox with acknowledgement, and mock UPI Pay Pause are available. Optional adapters deliver alerts via Telegram, FCM and Twilio voice. Full-stack and on-device verification are pending. [Phase 2 guide and test record](docs/phases/02-intervention.md)
- **Phase 3 · Android implementation complete, physical acceptance pending.** [Home, Protection, Settings and the new shield dialog](docs/phases/03-mobile.md#shortcut-launch-and-android-redesign) follow system appearance, as do the [citizen and family dashboards](docs/phases/02-intervention.md#dashboard-redesign). [Five-second WhatsApp checks](docs/phases/03-mobile.md#five-second-whatsapp-snapshots) run on the phone. iOS upload and push, automatic live call transcription, multi-day memory and offline protection are parked. The [family dashboard](docs/phases/02-intervention.md#whatsapp-chat-summary) shows one chat summary per eligible alert. Mobile includes the [debug Live Chat Shield conversation review](docs/phases/03-mobile.md#live-chat-shield-conversation-review) with [bubble identification and keyboard masking](docs/phases/03-mobile.md#whatsapp-bubble-identification), [screen-reading diagnostics](docs/phases/03-mobile.md#live-chat-shield-missed-messages), [cross-app protection, warning languages and citizen feedback](docs/phases/03-mobile.md#december-17-mobile-protection), the [post-call shield](docs/phases/03-mobile.md#post-call-shield) with [remembered recording folder and drag dismissal](docs/phases/03-mobile.md#recording-folder-and-dismissal), [contextual scoring and long recording review](docs/phases/03-mobile.md#contextual-protection-and-shared-recordings), [microphone mute checks and saved recording review](docs/phases/03-mobile.md#muted-cellular-call-and-saved-recording-fallback), [private call diagnostics](docs/phases/03-mobile.md#developer-call-diagnostics), [cellular screening setup](docs/phases/03-mobile.md#cellular-screening-setup), one-tap checks for unsaved calls and [speech recovery](docs/phases/03-mobile.md#speech-recovery) for missing summaries. After per-call consent, Satark transcribes, scores and alerts active family contacts automatically at 60/100. [Setup and verification](docs/phases/03-mobile.md#one-tap-call-checks)
- **Phase 4 · Intelligence and recovery:** Consented ScamBait, a fraud graph and recovery documents.
- **Phase 5 · Productisation:** Announced call bridge, privacy controls and platform readiness.
- **Phase 6 · Scale:** Distributed services, observability, on-device inference and managed deployment.

New contributors can start with the [Phase 1 walkthrough and file map](docs/phases/01-conversation-shield.md). The [phase index](docs/PHASES.md) links every phase and its change and verification history.

## AI / Codex phase workflow rule

1. Before starting any new phase, update [PROGRESS.md](PROGRESS.md) with full details of the completed phase, its test results, open issues and the upcoming tasks. Update this README’s high-level status and run steps whenever they change.
2. Start each new phase in a fresh coding session (in Codex use `/new`). Read `README.md` and `PROGRESS.md` first, then follow the handoff for that phase.

## Source layout

| Path | Entry point or contents |
| --- | --- |
| `apps/core` | Spring Boot entry point `satark.App`, Flyway migrations, S3 storage, scoring, SSE, Telegram webhook, sessions, consent, family delivery and mock payment decisions |
| `apps/ai` | FastAPI entry point `shield.service:app`, provider adapters, normalisers, Alembic, retrieval |
| `apps/mobile` | Flutter entry point `lib/main.dart`, Android and iOS runners, manual text analysis and mobile tests |
| `apps/web` | Next.js App Router entry point `app/page.tsx`, family dashboard at /family, payment simulation at /mock-upi, same-origin proxy, Playwright suite |
| `packages/contracts` | Public and internal OpenAPI JSON, generator and eight generated client modules |
| `packages/taxonomy` | Versioned stages and tactics |
| `eval` | Independently stored expected stages, synthetic transcripts, cached demo responses and media build scripts |
| `infra/compose` | Compose stack and initial database role setup |
| `docs` | [Engineering decisions](docs/DECISIONS.md) and [phase checkpoint](docs/PHASES.md) |

## Try Phase 2 locally

1. Sign in as **citizen** using **citizen-demo** and invite **family** under **Trusted Circle**.
2. Open a private browser window. Sign in as **family** using **family-demo**, then accept the invitation.
3. In the citizen window analyse **Digital arrest**. At 90/100 the warning explains why a payment request after secrecy is risky. Refresh the family dashboard to see and acknowledge its alert.
4. In the citizen window choose **Check a mock UPI payment**, select the new recipient and check the payment. The screen offers a spoken warning, payee-ID check and ten-minute cooling-off period. Reloading preserves the deadline. All payments are simulated.

The two-window exercise uses the built-in inbox and needs no provider credentials. The phase guide includes second-phone setup, per-recipient provider settings, audit tables and expected results. [Phase 2 walkthrough](docs/phases/02-intervention.md)

## Try an import

Choose a scenario and **Analyse conversation**. The timeline shows each speaker, stage, tactics, cumulative score and explanation. Switch the explanation selector to **தமிழ்** for Tamil. The URL can reopen the analysis while the local stack and its database are available.

Paste synthetic messages one per line, or select **Upload** for a WhatsApp TXT export. Prefix the user's own lines with `You:` or `Me:`. Common timestamped bracket and dash export formats and multiline continuations are supported. Unrecognised sender names are treated as the counterparty. The screenshot and WAV sample links on the upload tab are generated during the Docker build. Use the original files. Re-encoding changes their hashes.

Text and screenshot demos run without API keys after the initial build. The default screenshot path uses Tesseract. Cloud vision is attempted first when an LLM is configured. For audio supply `WHISPER_API_KEY` or use a configured OpenAI key. Sentences in an uploaded recording become turns with unknown speaker identity attributed to the counterparty.

## Configure optional integrations

Copy `.env.example` to `.env`. Set `LLM_PROVIDER` to `gemini` or `openai`, plus `LLM_MODEL` and `LLM_API_KEY`, to analyse new synthetic chats through your provider. The model must support images and JSON Schema output. The three exact demo transcripts use the bundled cache in either mode. Pass `--env-file .env` to Docker Compose when using those overrides.

Telegram requires `TELEGRAM_BOT_TOKEN`, a separate `TELEGRAM_WEBHOOK_SECRET` and a reachable HTTPS `PUBLIC_WEB_URL`. Register that origin plus `/webhooks/telegram` with Telegram's `setWebhook` and pass the same `secret_token`. Forward synthetic text or send the reviewed screenshot **as a file**. Telegram normally recompresses photos. Web conversation URLs require the owning citizen session. Unpaired Telegram intake replies in its original chat. The default Compose port binds to loopback. Use a private synthetic demo environment for a remote webhook.

Database and object-store volumes retain imports across restarts. `docker compose -f infra/compose/docker-compose.yml down` stops the stack. The development roles and sample passwords can be overridden before the volumes are first created with `POSTGRES_PASSWORD`, `CORE_PASSWORD`, `AI_PASSWORD`, `S3_ACCESS_KEY` and `S3_SECRET_KEY`. The configurable `DATABASE_URL` belongs to the AI service and uses the SQLAlchemy PostgreSQL psycopg URL format.

## Development and verification

The images install runtime and application dependencies. For host development use Java 25 (Java 21 bytecode), Maven 3.9+, Python 3.11+ (CI uses 3.12), and Node 26 with npm. The API generators use only Python's standard library. These commands start at the repository root.

```sh
python3 -m venv .venv
.venv/bin/python -m pip install -r apps/ai/requirements.txt
.venv/bin/python packages/contracts/generate.py --check
.venv/bin/ruff check apps/ai eval
.venv/bin/python -m pytest apps/ai
.venv/bin/python eval/run_eval.py

mvn -f apps/core/pom.xml verify

npm --prefix apps/web install
npm --prefix apps/web run lint
npm --prefix apps/web run test:proxy
docker compose -f infra/compose/docker-compose.yml up --build --wait
(cd apps/web && npx playwright install chromium && npm test)
```

Maven resolves dependencies, checks Java source and runs the scorer and PostgreSQL Testcontainers tests. Playwright exercises all demo timelines, Tamil rendering, reconnect/reload and local OCR against the actual services. To run just the Java unit suite without Docker, use `mvn -f apps/core/pom.xml -Dtest=ScorerTest,InterventionPolicyTest,IntakeTest,DemoScoreTest test`.

After editing either contract, run `python3 packages/contracts/generate.py` before changing consumers. Java clients take a Spring RestClient, Python clients take an httpx.Client, TypeScript uses same-origin Fetch and EventSource, and Dart uses package:http. For a server-side Telegram client supply its secret header on the injected HTTP transport.

The default evaluator makes fresh offline predictions without loading the demo cache. With a reachable migrated AI database, `DATABASE_URL`, `LLM_MODEL` and `LLM_API_KEY`, use `python eval/run_eval.py --provider gemini` or `--provider openai` for a fresh paid-model evaluation. Live provider evaluations send the synthetic corpus to the chosen provider.

With live-provider settings, `python eval/cache_demos.py /tmp/satark-demo-candidate.json` generates fresh responses for the three demos. Review their scores, explanations and regression expectations before replacing the bundled cache.
