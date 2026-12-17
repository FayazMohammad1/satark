# Phase 2 · Intervention

Phase 2 connects an owned conversation to a consented family inbox and a simulated payment check. The implementation includes optional outbound Telegram messages, Firebase Cloud Messaging (FCM) notifications and Twilio voice calls. The Docker, browser and physical-device acceptance runs still need confirmation. [Verification record](#verification)

## Run the two-account demo

From the repository root with Docker Engine and Compose v2 running:

```sh
docker compose -f infra/compose/docker-compose.yml up --build -d --wait --wait-timeout 300
docker compose -f infra/compose/docker-compose.yml ps
curl -fsS http://localhost:3000/api/health
```

1. Open [Satark](http://localhost:3000) and sign in as **citizen** with **citizen-demo**. Open **Trusted Circle**, select **family** and click **Invite contact**.
2. Open a private window or a separate browser profile. Sign in as **family** with **family-demo**. Read the consent notice and choose **Accept invitation**. Each browser needs its own cookie jar.
3. In the citizen window, open **Conversation Shield**, select **Digital arrest**, then **Analyse conversation**. The five turns score 0, 12, 28, 53 and 90. At 90 the warning explains that a request for money followed pressure to keep the conversation secret. Switch the explanation language to Tamil to read the translated warning.
4. In the family window, choose **Refresh alerts** or wait for the 15-second refresh. The summary includes the citizen, trigger, score and time. Choose **Acknowledge**. Family accounts can read shared summaries. The full transcript stays with its owner.
5. In the citizen window choose **Check a mock UPI payment**. Select **New recipient**, then **Check payment**. Try **Read warning aloud**, **Check payee ID** and **Start ten-minute pause**. Reload and check again to see the same deadline. Check again after it expires to allow the simulation. **Known recipient** exercises the allow path immediately. A contact with a configured phone number has a call link.
6. Choose **Notify Trusted Circle** to share the qualifying event with currently consented contacts. The same contact sees one inbox entry across repeated requests. In the family window choose **Revoke consent** and refresh. Its alerts disappear and queued delivery checks that revocation before dispatch.

The default demo runs with no paid channels. Other synthetic accounts are `citizen2`, `family2`, `family3` and `family4`. Each default password is its account name followed by `-demo`. Pending and accepted invitations share a three-contact limit per citizen. Either participant can revoke an invitation. A new invitation requires fresh acceptance.

## Request flow and storage

1. Core authenticates the seeded account. A one-hour, signed HS256 JWT is returned in an HttpOnly, SameSite=Strict cookie. The same-origin web proxy forwards the cookie for Fetch and EventSource. Core enforces the role and conversation owner on import, analysis, streaming and payment checks. A user can only acknowledge an alert addressed to an active relationship they belong to.
2. Core owns the warning policy. Above 60 gives a citizen warning. Above 75 arms Pay Pause and alerts active contacts. A payment request anywhere after isolation also triggers both interventions, even below 61. An intervention stays active for the rest of the conversation. The UI translates citizen warnings into English or Tamil.
3. In the transaction that commits the first qualifying frame, core records the incident and its evidence summary, inserts an inbox entry per active relationship, and queues each configured outbound channel. Uniqueness constraints deduplicate analysis and explicit requests. The inbox is available as soon as that transaction commits. Consent granted later can receive an earlier incident only when the owner explicitly shares it.
4. Core checks the authenticated owner's saved evidence for the selected synthetic payee. An unfinished analysis without an incident returns `pending`. A high-risk new payee returns `pause`. Starting a cooldown stores one database deadline for that conversation and simulated new payee. Repeated checks preserve the deadline. The page offers a call link, a displayed recipient ID and browser speech. No payment provider participates.
5. A background worker takes a queued delivery, locks its contact, checks active consent, and sends the contextual summary to the configured destination. It retries provider failures after 30 seconds, up to three attempts. Delivery status and consent, acknowledgement and cooldown events are auditable. Provider acceptance is distinct from receipt on a device. If a provider accepts a send and core fails before recording that response, a retry can duplicate the external notification.

Flyway V2 adds `accounts`, `contacts`, `incidents`, `family_alerts`, `alert_deliveries` and `intervention_audit` in the **core** schema, plus `owner_name` on conversations. V1 rows keep a null owner and are inaccessible to browser accounts. Reimport a synthetic chat as its owner to use Phase 2. Unpaired Telegram intake still replies in the originating chat and keeps its transcript outside browser accounts. AI continues to own labels, pgvector reference data and its existing schema. The existing Compose volumes retain data.

## Optional provider and device setup

Copy `.env.example` to `.env` if you need overrides. From the repository root, apply changes with:

```sh
docker compose --env-file .env -f infra/compose/docker-compose.yml up --build -d --wait
```

Before making the app reachable beyond localhost, replace **all six** `PASSWORD_*` values, set `SESSION_SIGNING_KEY` to a private random value of at least 32 bytes, and set `PUBLIC_WEB_URL` to the HTTPS origin. Core sets the Secure cookie flag for HTTPS. With a blank signing key core generates one at startup, so a core restart requires a new login. Configure trusted destinations with the family account holder before they accept the invitation. Substitute `FAMILY2_`, `FAMILY3_` or `FAMILY4_` for another account.

| Channel | Setup |
| --- | --- |
| Family inbox | Open the family dashboard in its own browser session. For a physical phone use a private HTTPS endpoint forwarding to the local web service. Compose publishes on loopback by default. |
| Telegram | Set `TELEGRAM_BOT_TOKEN` and `FAMILY_TELEGRAM_CHAT` to the recipient's verified chat ID. Have the family member start the bot. Outbound delivery uses the Bot API. The separate webhook secret is needed only for inbound chat intake. |
| FCM | Enable the Firebase Cloud Messaging API. Set `FCM_PROJECT_ID`, `FCM_CREDENTIALS` (the service-account JSON with send permission, as a single quoted dotenv value) and `FAMILY_FCM_TOKEN` (a current registration token from a messaging-enabled recipient app in the same project). The adapter obtains a scoped access token and sends an HTTP v1 notification. The dashboard itself receives inbox updates by polling. |
| Voice and calling | Set `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, a voice-capable `TWILIO_FROM` number and the verified E.164 `FAMILY_PHONE`. Twilio places a call and reads the summary. Trial accounts require a verified destination. Setting only the family phone enables the citizen's manual call link after consent. |

To measure delivery, accept the invitation on the phone first, then analyse a fresh Digital arrest chat. Compare the incident timestamp with the receipt time on the device. Record the channel, elapsed time, browser speech result and whether revocation prevents later alerts. To inspect the local outbox from the project root:

```sh
docker compose -f infra/compose/docker-compose.yml exec db psql -U postgres -d satark -c 'SELECT channel,state,attempts FROM core.alert_deliveries ORDER BY next_attempt DESC;'
```

## File map

| Path | Responsibility |
| --- | --- |
| `packages/contracts/public.json`, `generate.py`, `generated/{java,typescript,python,dart}` | Session, contact, family alert, payment, and per-frame warning contracts and generated public clients. For native clients supply a cookie-aware HTTP transport. |
| `apps/core/pom.xml`, `src/main/resources/db/migration/V2__intervention.sql`, `risk.properties` under core resources | JWT and Google authentication libraries, persisted relationships and incidents, and configured score thresholds. |
| `apps/core/src/main/java/satark/Sessions.java`, `RequestFilter.java` | Sign-in, JWT validation, role checks, cookie lifetime and account/IP rate limits. |
| `ConversationApi.java`, `Conversations.java`, `InterventionPolicy.java`, `Telegram.java` in the same package | Owned imports, protected analysis and streams, ordered risk decisions, transactional incident creation, unpaired bot intake. |
| `InterventionApi.java`, `Interventions.java` | Contact invitation, consent, recipient inbox, acknowledgement, audit and mock payment decisions. |
| `FamilyChannels.java`, `AlertDispatcher.java`, `App.java` | Optional provider adapters, consent-checked retry queue and scheduling. |
| `apps/web/components/session.tsx`, `app/layout.tsx`, `app/proxy.ts`, `app/api/[...path]/route.ts` | Login, account navigation, same-origin request checks and session-cookie forwarding. |
| `apps/web/app/page.tsx`, `app/family/page.tsx`, `app/mock-upi/page.tsx`, `app/style.css` | Citizen analysis and warnings, Trusted Circle, family inbox, and the spoken mock payment pause. |
| `.env.example`, `infra/compose/docker-compose.yml` | Local accounts, signing settings and optional per-recipient delivery destinations. |
| `apps/core/src/test/java/satark/{InterventionPolicyTest,InterventionsDatabaseTest,SessionsTest,TelegramTest}.java`; `apps/web/tests/{shield,intervention}.spec.ts` | Boundaries, V1 upgrade, consent, failed delivery and retry, cooldown, session rejection, Telegram and two-browser exercise. |

## Verification

Use Java 25 and Maven 3.9+, Python 3.11+ (CI uses 3.12), Node 26 and Docker Compose v2. Maven resolves the Java dependencies. Start the stack above before the browser suite. Run from the repository root:

```sh
python3 packages/contracts/generate.py --check
mvn -f apps/core/pom.xml verify
npm --prefix apps/web install
npm --prefix apps/web run lint
npm --prefix apps/web run test:proxy
(cd apps/web && npx playwright install chromium && npm test)
```

| Check | Observed result |
| --- | --- |
| Contract regeneration, Compose configuration, whitespace | Passed locally. |
| Scorer and intervention policy | Nine JUnit tests passed on Java 21 with cached JUnit libraries, including 60/61, 75/76 and ordered payment without authority. |
| Web session proxy | All three Node 26 tests passed for login cookies, SSE session forwarding and Telegram isolation. The suite is in `apps/web/tests/session-proxy.test.mjs`. CI runs it through `apps/web/package.json`, and Playwright discovers its separate browser specs via `apps/web/playwright.config.ts`. |
| Web application and generated TypeScript client | Strict application-source type check passed with cached TypeScript and React types. The pinned Next.js build and Playwright tests still need a run. |
| AI regression | 12 tests passed on Python 3.12 with cached dependencies. Fresh offline evaluation matched 232/232 stages, and all 20 normal chats stayed at zero. |
| Maven, Testcontainers, Compose startup and Playwright | Maven Central could not be reached, pinned npm dependencies were unavailable, and this workspace was denied access to the running Docker socket. Full verification is pending. |
| Physical phone and provider acceptance | Pending a consented recipient, configured destination, and observed receipt and speech on that device. |

[Phase index](../PHASES.md) · [Phase 1 scoring and storage](01-conversation-shield.md)

## December 15 · Family inbox

The [family dashboard](http://localhost:3000/family) now has a contact list, unseen counts, timestamped activity bubbles, distinct call and payment entries and an acknowledgement control. Choose a citizen to switch threads. Newest episodes appear first with activity inside each episode in chronological order. The inbox polls every 15 seconds. Acknowledgement marks the episode seen. Revoking consent removes access. New qualifying escalations reopen the episode.

Web `app/family/page.tsx` and `inbox.css` render the conversation view. The API proxy forwards the reviewed-call route. Core `Interventions.java` reads active consent and the V7 activity fields through the updated FamilyAlert contract. Legacy summaries still render. The [mobile checkpoint](03-mobile.md#december-15--family-activity-and-reviewed-calls) covers the event source, permissions, Docker commands, tests and provider setup.

The Next.js Compose build passed. In Chrome with synthetic API responses, selecting Acknowledge displayed Acknowledged and six activity/alert bubbles fit without horizontal overflow at 1160 and 390 pixels. The live family API returned the expected five events for a synthetic paired call. Original end-to-end consent revocation was not rerun.

## Newest-first session threads

The December 15 update groups each mobile episode in a dated card. The latest activity determines the order of sessions and contacts. Within a card, new activity appears at the top. Open an older card to inspect its history. An attached transcript reads in speaking order. Acknowledgement remains separate from expanding a session.

The family page, SessionThread.tsx and inbox.css render start/update times, a brief interpretation and a recommended check alongside the score. Legacy alert summaries remain available. Active family consent and the citizen’s explicit transcript choice control access. [Core, AI and mobile data flow](03-mobile.md#english-speaker-review-and-session-threads)

The Compose web build passed. A temporary Chrome test using synthetic API responses verified ordering by latest event, acknowledgement and caller/receiver expansion at widths 390 and 1160 without horizontal overflow. The committed regression is apps/web/tests/family-threads.spec.ts. Run `(cd apps/web && npx playwright test tests/family-threads.spec.ts)` after the README dependency setup. The standalone Playwright runner was not exercised in this checkout.

## Automatic call transcripts

SessionThread.tsx now distinguishes **Read automatic transcript** from a citizen-reviewed transcript. For the opt-in phone workflow the family receives a generated summary and English speaker dialogue at 60/100 or above. The speaker labels are estimates. The existing active-consent, session and acknowledgement controls apply. The live synthetic high-risk call produced one family entry and the benign test produced none on retry. [One-tap setup and verification](03-mobile.md#one-tap-call-checks)

### WhatsApp summary availability

December 15. apps/web/app/family/SessionThread.tsx labels message and call scores separately. When an alerted session contains a WhatsApp notification and no shared review, the thread explains that only notification activity is visible. The notice disappears when a summary or transcript arrives through the existing family polling path. This is session-level information. It does not disclose why recording or sharing did not happen. Core still owns access checks and PostgreSQL activity storage. No additional setup. [Phone diagnostics](03-mobile.md#whatsapp-summary-diagnostics)

Rebuilt with `docker compose --env-file .env -f infra/compose/docker-compose.yml up -d --build --wait web`. For the standard Node 26 setup use `(cd apps/web && npm install && npx playwright install chromium && npm test -- family-threads.spec.ts)`. Bundled Chromium was absent here. Ran apps/web/tests/family-threads.spec.ts using the container’s Playwright dependencies and a temporary config selecting installed Chrome against http://127.0.0.1:3000. Both mocked family tests passed, covering missing summaries, reviewed dialogue and automatic English speaker turns.

### Context and imported call alerts

December 16. [Phase 3 setup, service ownership and verification](03-mobile.md#contextual-protection-and-shared-recordings). The existing active contact and device checks still apply. Core MobileApi.java preserves episode linkage for the selected call. High-risk shared recordings update that thread. A linked summary can be shared without the transcript. A private check cannot create a family alert. V9 expands the existing shared transcript column. SessionThread.tsx in apps/web/app/family displays the contextual explanation and score. inbox.css constrains the height of long expanded dialogue. Call state entries do not claim to contain audio. The web API route allows the new owned calls list and recording review through its existing no-store proxy.

Using Node 26, the normal test command after starting Compose is `(cd apps/web && npm install && npx playwright install chromium && npm test -- family-threads.spec.ts)`. Used the local container dependencies and installed Chrome with the temporary configuration described above. All three apps/web/tests/family-threads.spec.ts tests passed, including contextual explanations and metadata-only call status. Live synthetic alerts for the same call and long transcript remained in a single family session. Actual device share acceptance remains pending.

### Left-aligned family activity

December 16. In apps/web/app/family/inbox.css the green payment bubble inherits the same left edge and corner shape as calls and messages. Both right alignment rules were removed. Session order, timestamps, colors, acknowledgements and the alert API stay unchanged. apps/web/tests/family-threads.spec.ts checks the rendered left coordinates of all three event types. With Compose rebuilt as in the [mobile guide](03-mobile.md#post-call-shield), all three Chrome tests passed using the local Playwright setup above. No database or provider changes for this layout.

### Citizen callback requests

December 17. [Phase 3 protection checkpoint](03-mobile.md#december-17-mobile-protection) covers runtime versions, setup, migration, exact root commands and pending phone checks. The paired phone posts a warning ID and one enumerated choice via apps/web/app/api/[...path]/route.ts to core MobileApi.java. V10__mobile_protection.sql adds private feedback and a callback timestamp on the device signal. Only an explicit family choice for an existing warning with a linked active alert reopens the thread. Duplicate requests for the same warning are idempotent. The other four choices remain private. Neither acknowledgement nor feedback trains the model.

Core Interventions.java adds a timestamped callback entry to the existing authorized family view. The family SessionThread.tsx shows it above the original explanation while unacknowledged. Remote support activity carries its own description and does not imply payment. No new external delivery channel. apps/web/tests/family-threads.spec.ts passed four Chrome tests, including the retained risk explanation. apps/mobile/integration/protection_smoke.py exercised acknowledgement, private feedback, callback replay and contextual notes against the running Compose services with a temporary demo pairing. Actual Android notification taps and family response still need phone acceptance.

### WhatsApp screen context

December 17. See the [mobile checkpoint](03-mobile.md#live-chat-shield-conversation-review) for scope, ownership, build commands and device checks. Core MobileApi.java requires a recent same-device WhatsApp notification for the same pseudonymous sender. Core labels screen observations and apparent citizen replies separately from ordinary notifications. The dashboard now groups this evidence as described below. No new family API, database migration or transcript field. The existing summary and duplicate-warning rules apply. apps/mobile/integration/protection_smoke.py passed against Compose with local demo accounts, including rejection of a screen event linked only to SMS, labelled activities and callback replay. The user subsequently confirmed the Android chat test worked.

### WhatsApp chat summary

December 17. The family dashboard now shows the existing context assessment once under **WhatsApp chat summary** when an alert contains WhatsApp screen observations. Previously each estimated incoming message and reply created a separate generic bubble. For an alert without a context assessment, keep the original alert explanation. Never invent chat text or relabel a call review as a chat summary. The assessment can include other evidence in the same session and reflects the decision at alert time.

- In apps/web/app/family, page.tsx continues polling every 15 seconds. SessionThread.tsx filters notification_event notes with the core prefix `WhatsApp screen ·` from displayed activities only. It uses all timestamps for session start and last update. The count covers visible activities. An empty activity list has no expander. Ordinary notifications, payment, call transcripts, callback and acknowledgement stay intact. Keep the prefix in sync with MobileApi.java if the API changes.
- Core Interventions.java still serves authorized alerts and events through GET /api/alerts/family. PostgreSQL core.mobile_alerts and core.device_signals remain unchanged. There is no additional model call, raw chat storage, API change or database migration. This display change also applies to earlier sessions on reload. See [Android acceptance](03-mobile.md#phase-3-acceptance-status).
- apps/web/tests/family-threads.spec.ts adds screen-only and mixed-session regression coverage. It failed before the fix with eight repeated notes. All five family tests passed after the local Next.js production rebuild. A read-only Chrome check of the local demo family account found 25 screen notes in the API, one summary card and zero repeated screen rows. Health returned OK.

From the repository root, use Docker Compose v2 and Node 26. For a new environment start [the stack](../../README.md#how-to-run-and-test) first. For the existing running stack with a configured root .env, the targeted rebuild and standard tests are

```sh
docker compose --env-file .env -f infra/compose/docker-compose.yml up -d --build --wait --no-deps web
curl -fsS http://127.0.0.1:3000/api/health
(cd apps/web && npm install && npx playwright install chromium && npm test -- family-threads.spec.ts)
```

This machine used the existing temporary Playwright dependencies and installed Chrome with the following equivalent runner. The portable source uses the standard command above.

```sh
NODE_PATH=/private/tmp/satark-web-call node /private/tmp/satark-web-call/@playwright/test/cli.js test --config=/private/tmp/satark-web-call/check.cjs --output=/private/tmp/satark-web-call/results family-threads.spec.ts
```

### Dashboard redesign

December 17, 2026. Citizen review, sign-in, Trusted Circle, the family inbox and mock payment screens now use the system light or dark setting. A shared shield mark, teal header, responsive panels and clearer source selection connect the two dashboards. Family shows the outstanding acknowledgement count and visible unread indicators. Calls, payment activity and messages remain left aligned. The [single chat summary](#whatsapp-chat-summary), polling, privacy and acknowledgement rules are unchanged.

- apps/web/components/identity.tsx owns the shared mark and banner, components/session.tsx the sign-in and account navigation. app/page.tsx and app/style.css handle the citizen timeline, risk display and shared theme variables. app/family/page.tsx, SessionThread.tsx and inbox.css handle contacts, session state and responsive alert cards.
- Existing Next.js session and alert calls still go to Java core and its PostgreSQL tables. No API, AI, database, dependency or third-party configuration change. See the [Android counterpart](03-mobile.md#shortcut-launch-and-android-redesign).
- Reused the [Node 26 and Docker commands](#whatsapp-chat-summary) from root including the targeted web rebuild, health request and existing Chrome runner. The production build succeeded and health returned OK. All seven tests in apps/web/tests/family-threads.spec.ts passed. Two new tests cover both dashboards at 360 pixels and both color schemes. Inspected desktop and phone previews with synthetic records, removed a low-contrast background transition and verified the refreshed views. The live dashboard is at http://127.0.0.1:3000/family.

### Shared shield icons

December 17, 2026. apps/web/components/mark.json stores the shield silhouette with a transparent check. components/identity.tsx renders it in both themes. Next.js exposes app/icon.svg and app/apple-icon.png as public metadata icons, including on sign-in. apps/web/scripts/icons.cjs generates the browser, launcher, Flutter and Android vector assets. See [artwork generation and Android setup](03-mobile.md#shared-shield-and-first-install). There are no API, provider or data changes.

Rebuilt the web image and ran the [existing dashboard checks](#whatsapp-chat-summary) with Chrome and the temporary Playwright config. All eight tests in apps/web/tests/family-threads.spec.ts passed, including a signed-out check that the browser icon loads and matches the header path and that the touch icon is linked. Health returned OK.

## Requested app alerts

December 17, 2026. The [mobile signal handler](03-mobile.md#guided-access-and-requested-apps) writes a source, requested app and observed opening to the existing family episode. The dashboard reads the same core inbox. `apps/web/app/family/SessionThread.tsx` avoids treating every app opening as a payment and folds screen submissions into the chat summary. `apps/web/tests/family-threads.spec.ts` checks the Telegram wording. No new database, Docker or provider setup is required.

Rebuilt with [README step 1](../../README.md#how-to-run-and-test). All nine family dashboard tests passed with the project Playwright 1.65.2 runner in a temporary directory and the installed Chrome channel. Equivalent command with web dependencies and Chromium installed is `(cd apps/web && npx playwright test family-threads.spec.ts)`. Browser tests use synthetic responses. Live paired family delivery for this new rule remains unverified.

## Completed WhatsApp review

December 17, 2026. [Live Chat Shield](03-mobile.md#automatic-whatsapp-scoring) now scores the matched chat automatically on Stop or timeout. At 60/100 or above, core refreshes the existing episode card even after a recent preview warning. The family inbox shows Gemini’s short explanation and score under **WhatsApp chat summary**. Screen observations stay out of the message list. Other activity and acknowledgement remain available. No dashboard schema or provider changes were needed.

The `apps/web/tests/family-threads.spec.ts` fixture now covers the final `screen_share` event alongside the earlier message format. All nine Chrome checks passed against the rebuilt stack with the temporary Playwright runner described above. Reproduce with `(cd apps/web && npx playwright test family-threads.spec.ts)` after browser setup. The user confirmed the updated flow worked well. Separate delivery results for each capture ending were not recorded.
