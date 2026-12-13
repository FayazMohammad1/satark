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
