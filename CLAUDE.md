# CLAUDE.md — backend (ms-personal-routine-manager)

## Status
- Pre-production. Flyway owns the schema; deploy to EC2 is a manual workflow (see Deployment); CI/CD hardening is deferred for cost.
- Open bugs: `../AI-project-docs/bugs/` (skip `.done.*`).

## Commands

```bash
docker compose up -d database mailpit          # PostgreSQL on port 5469 (needed by `local`); test inbox http://localhost:8025
./gradlew bootRun                              # default profile `local`
SPRING_PROFILES_ACTIVE=fast ./gradlew bootRun  # H2 in memory, no DB
./gradlew build -x test                        # JAR → build/libs/
./gradlew release                              # bootJar → release/routinemanager-<version>.jar
./gradlew runRelease -Pprofile=local           # run the release JAR
docker compose -f docker-compose.prod.yml -f docker-compose.dev.yml --profile observability up -d --build  # prod stack + Alloy/Loki/Prometheus/Grafana (localhost:3000); needs bootJar first
```

- Spring Boot Admin (local and prod profiles): UI at http://localhost:8080/admin (prod: https://api.milosbytomm.site/admin via Caddy); basic auth `SBA_USER`/`SBA_PASSWORD` (local default admin/admin; prod required, the app fails to start if blank); the app registers itself. `/actuator/**` also needs that basic auth in local/prod, except `prometheus` and `info`. Other profiles have no SBA server and the client is off.
- Swagger UI (local and prod): /swagger-ui.html, spec at /v3/api-docs; same basic auth as /admin. Off in other profiles. "Authorize" takes the JWT access token for try-it-out.
- `/actuator/prometheus` is open without a JWT (Alloy scrapes it): safe only because Caddy 404s `/actuator*` (except `/actuator/info`, public on purpose) and the app publishes no port. Keep it that way.
- `-Pprofile` is read only by `runRelease`, never by `bootRun`: use `SPRING_PROFILES_ACTIVE`.
- Test commands: see "Testing strategy".

## Profiles

| Profile | DB | Auth | Purpose |
|---|---|---|---|
| `fast` | H2 in memory; `application-fast.yml` sets `H2Dialect` (the global PostgreSQL dialect emits `FOR NO KEY UPDATE`, which H2 rejects) | Off (`allowAll=true`) | Quick local dev |
| `local` (default, set in `application.yml`) | PostgreSQL localhost:5469 | Off (`allowAll=true`) | Full local stack |
| `test` | H2 or Testcontainers Postgres (`src/test/resources/application-test*.yml`) | JWT filter | Automated tests |
| `sit` | PostgreSQL localhost:5469 | JWT filter | Staging/integration |
| `prod` | External PostgreSQL | JWT filter | Deployed stack (`docker-compose.prod.yml`) |

- `application.yml` holds shared config; profile files override the datasource.

## Architecture
- Spring Boot 4.1, Java 25, Gradle. REST API with JWT auth, PostgreSQL, Gemini via Spring AI (the "Buddy" assistant).
- Packages under `com.tom.payment.routinemanager`: `api`, `config`, `dto`, `funcs`, `model`, `repository`, `service` (+ `activity`, `aitools`, `chat`, `checkin`, `cronjobs`, `noticed`, `reflection`).
- Pure business rules live in `funcs/` (no Spring, no DB) and get unit tests.
- Feature specs live in `../specs/<ID>-<slug>/` (closed ones: `.done.*`). Read the relevant one before changing a feature.
- Feature details load from `.claude/rules/*.md` when you work on matching code.

## Cross-cutting rules
- Every `{userId}` endpoint calls `CurrentUserGuard`: 404 unknown user, 403 when the JWT user ≠ `{userId}`.
- Look up every user-owned entity by (user, id); 404 when it isn't the user's.
- A user's date comes from `UserTimeService.today(user)` (zone: `zone(user)`); any other instant from the injected `Clock`. Never `LocalDate.now()` or `LocalDate.now(clock)` for a user's date.

## Testing strategy

Three kinds of test, set by package and name (constitution Principle II; spec `../specs/.done.F008-technical-enhancement-update-backend-testing-structure/`). `unit/TestStructureRulesTest` enforces the rules below.

| Kind | Where / name | What it covers | Rules |
|---|---|---|---|
| **Component** (default) | `component/<Flow>ComponentTest`, extends `support/BaseComponentTest` | One main user flow through the public API: success path plus main refusals (400/401/403/404/409). Check status, JSON body and, on writes, stored rows | Real sign-in: `newUser()` registers and verifies the email through `/api/v1/auth/*` (the code comes from `mail`, a recording `JavaMailSender`: `latestCode(email)`) and `as(user, request)` sends the real bearer token. Don't call services instead of API routes (the one exception: Buddy's tool methods, which only the AI calls). Don't repeat a rule's edge cases here |
| **Unit** | `unit/<Rule>Test` | One core business rule and its edge cases (colours, overlap cap, template choice, day rules, chat paging/compaction, settings validation, plan-vs-reality) | Plain JUnit 5, no Spring, no database, never mock storage. Pull a rule out of storage code first (`funcs/`, property records) |
| **Integration** (max 10) | `integration/<Connection>IntegrationTest`, extends `BaseComponentTest` | One external connection: PostgreSQL-only behaviour (`@RequiresPostgres`), the JWT/security setup | Skipped (not passed) on H2 |

- **One Spring context per run.** All Spring test config lives in `BaseComponentTest` (profiles, MockMvc with the security filter chain, the AI spies `buddyAi`/`chatSummarizer`/`goalReviewer`). Subclasses add no `@SpringBootTest`, `@TestPropertySource`, `@MockitoBean`/`@MockitoSpyBean` or `@DirtiesContext`.
- **Controlled time and AI.** `clock` (`support/MutableClock`) is the `Clock` bean, fixed at Wed 2026-11-18 09:00 and reset after each test. The test profile uses the mock AI (`spring.ai.active=false`) and needs no `GEMINI_API_KEY`. `@Async` chat compaction and verification emails run inline in tests: never poll or sleep for it.
- **Refusals.** Check every 4xx/5xx with `andExpect(error(HttpStatus.X))` from `BaseComponentTest`: it checks the status and the whole `ApiError` shape. A bare `status().isNotFound()` fails `TestStructureRulesTest`. Check the message text separately where the flow promises one.
- **Data.** Every test creates its own users; nothing is rolled back. Use repositories only to check stored state or to seed states the API can't create.
- **Database.** H2 by default (`application-test-h2.yml`); `-PtestDb=postgres` uses a Testcontainers `postgres:17` (Docker required, no fallback to H2). CI always uses Postgres.
- **New code:** a component test for every new flow or flow fix, unit tests for new rules.
- **Bug fixes** start with a failing test: a component test for a flow bug, a unit test for a rule bug.
- **While working**, run the class you're changing; run the full suite before closing a task.
- **Flow map:** `docs/test-flows.md` lists which test covers each flow, rule and connection. Update it when you add, remove or change a test class.

```bash
./gradlew test                                                   # everything, H2 (no Docker)
./gradlew test -PtestDb=postgres                                 # everything, Testcontainers Postgres (what CI runs)
./gradlew test --tests '*DailyRoutineComponentTest'              # one class
./gradlew test --tests 'com.tom.payment.routinemanager.unit.*'   # one kind
```

With Colima instead of Docker Desktop, Testcontainers needs `DOCKER_HOST=unix://$HOME/.colima/default/docker.sock` and `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`.

## Conventions
- Lombok (`@Getter`, `@Setter`, `@NoArgsConstructor`, `@RequiredArgsConstructor`, `@Slf4j`, `@Data`); constructor injection.
- `@JsonManagedReference` / `@JsonBackReference` on bidirectional JPA relations (no infinite recursion).
- `@Transactional` on every service write method. UUID primary keys (`GenerationType.UUID`).

## Rules for new code (from the constitution)
Existing code doesn't follow all of these yet; new and substantially changed code must.
- **DTOs:** request/response bodies are Java records, never JPA entities. Validate input with Bean Validation (`@Valid`, `@NotNull`, …).
- **Errors:** every error returns the one `ApiError` body (`status`, `error`, `message`, `timestamp`), via `GlobalExceptionHandler` or, for the security 401, the entry point in `SecurityConfig`. No second format (no RFC 9457). Never put stack traces, SQL or class names in the body.
- **Security:** secrets come only from env vars. Never log tokens, prompts or chat content at INFO or above. The JWT key must come from a secret, not be generated at startup.
- **AI tools:** register only the tools a chat context needs; take the user id from the security context, never from model output; validate tool arguments like user input; destructive bulk actions need user confirmation in the UI.
- **Logging:** SLF4J only (no `System.out`); log an error once, where it's handled. Loggers use Lombok `@Slf4j`, never `LoggerFactory`.
- **Correlation (T007):** clients may send `X-Correlation-Id` (`[A-Za-z0-9_-]{1,64}`, else a UUID is generated); it is echoed in the response. MDC keys `correlationId`/`userId` show on every log line; `@Async` tasks inherit them, scheduled runs get `job-<uuid>`.

## Schema (Flyway)
- Migrations in `src/main/resources/db/migration` (`V1__baseline.sql` = the schema as of 2026-12-01) run on startup; Hibernate only validates (`ddl-auto: validate`).
- Exception: `fast` and the H2 tests turn Flyway off and use `create-drop` (the migrations are PostgreSQL-only). Postgres tests and CI build the schema from the migrations.
- A change = a new `V<n>__<what>.sql`; never edit an applied migration.
- Changes are additive and backward compatible (expand → migrate → contract): don't rename/drop a column, enum value, palette id or setting key in one release.
- A local DB built by Hibernate before Flyway must be reset once: `docker compose down -v`.

## Deployment
- **CI** (`.github/workflows/gradle-publish.yml`, push/PR to `main`): `./gradlew clean build -PtestDb=postgres`; uploads the test report on failure. Builds no image, deploys nothing.
- **CD** (`.github/workflows/deploy.yml`, manual "Run workflow"): `bootJar` → image to `ghcr.io/tangtaidvlp/routinemanager` (`:<sha>`, `:latest`) → AWS via GitHub OIDC → SSM on EC2 runs `docker-compose.prod.yml` in `/opt/app` (secrets in `/opt/app/.env`). It runs no tests: check CI is green first. EC2 notes: `AWS_DEPLOYMENT.md`.
- **Prod stack** (Caddy + app + Postgres, profile `prod`; only Caddy publishes 80/443, `/actuator*` is 404 except `/actuator/info`; `/admin` and Swagger UI are proxied (basic auth)): `cp .env.example .env`, fill it (the app won't start without `SBA_*` and `MAIL_HOST`/`USERNAME`/`PASSWORD`/`FROM`), `docker compose -f docker-compose.prod.yml up -d`. `API_DOMAIN=localhost` tests it locally. Containers log to CloudWatch `/routinemanager/*` (awslogs driver), so running this file alone needs AWS credentials; locally use the prod-like command below (dev override switches logging to `json-file`).
- **Prod-like locally:** `./gradlew bootJar -q && docker-compose -f docker-compose.prod.yml -f docker-compose.dev.yml up -d --build` (`https://localhost` with Caddy's local CA, no `.env`).
