# Project Roadmap — Inventory Management System

> Status: **Draft for owner review** · Created 2026-12-12
> Owner / approver: @Raygit2024 · Pace: ~10 h/week · Target runtime: Docker Compose

This roadmap takes the project from "working microservices demo" to a complete,
secured, observable, tested full-stack system, delivered through a reviewed PR
workflow on GitHub.

**Decisions already made by the owner**

| Topic | Decision |
| --- | --- |
| API security | Keycloak (OAuth2 / OpenID Connect), JWTs validated at the Gateway and in services |
| Frontend | React + TypeScript (Vite) |
| New backend capabilities | Real stock deduction, Customer service, Notification service, mock Payment service |
| Runtime target | Everything starts with `docker compose up`; cloud deployment is an optional stretch |

---

## 1. Where the project stands today

**Done well:** three business services, Eureka discovery, client-side load
balancing, Kafka producer/consumer, separate databases, a clear README.

**Gaps found while reviewing the code** (each becomes an issue):

| # | Finding | Where | Severity |
| --- | --- | --- | --- |
| G1 | MySQL `root` password is committed in plain text and has been in git history since the first commit; the repo is **public** | `*/application.properties` | **Critical** |
| G2 | `order` depends on the `inventory` and `product` Maven modules to reuse their DTOs, so services are coupled at build time | `order/pom.xml`, `OrderService.java` | High |
| G3 | Kafka event is published **before** validation and persistence; consumer only logs, stock is never deducted | `OrderController.java`, `OrderConsumer.java` | High |
| G4 | Entity IDs have no `@GeneratedValue` (`Order`, `Inventory`, `Product`), so clients must invent IDs | `model/*.java` | High |
| G5 | Kafka consumer trusts all packages (`trusted.packages=*`) | `inventory/application.properties` | Medium |
| G6 | `@CrossOrigin` open on every controller; no auth, no input validation | controllers | Medium |
| G7 | `assert` used for null checks (disabled at runtime), `System.out.println` logging, `Delete` returns "User id ... deleted" | `OrderService.java` | Medium |
| G8 | No timeouts/retries/circuit breakers on WebClient calls | `OrderService.java` | Medium |
| G9 | Schema managed by `ddl-auto=update` (no migrations) | all services | Medium |
| G10 | Only `contextLoads()` tests; they need live MySQL/Kafka, so CI cannot run them | `src/test` | Medium |
| G11 | Non-REST URLs (`/getOrders`, `/createOrder`, ...) | controllers | Low |
| G12 | Leftover Maven archetype files, explicit versions that fight the Spring Boot BOM (`webflux 4.1.0`, `spring-kafka 4.1.3`), unused H2 | `discoveryServer/`, `pom.xml` | Low |
| G13 | No Docker Compose for the stack, no CI, no Maven wrapper | repo root | Medium |
| G14 | `mvn package` fails outside IntelliJ: every module is repackaged as a Spring Boot fat jar, so `base`/`inventory`/`product` classes cannot be imported by other modules | `pom.xml`, `base/` | High |

---

## 2. Target architecture

```mermaid
graph TD
    UI[React + TS frontend] -->|HTTPS + JWT| GW[API Gateway]
    UI -->|login, PKCE| KC[Keycloak]
    GW -.->|validate JWT| KC

    GW --> PROD[Product]
    GW --> INV[Inventory]
    GW --> ORD[Order]
    GW --> CUST[Customer]
    GW --> PAY[Payment - mock]

    ORD -->|REST + circuit breaker| INV
    ORD -->|REST + circuit breaker| PROD

    ORD -- outbox --> K[(Kafka)]
    K --> INV
    K --> PAY
    K --> ORD
    K --> NOTIF[Notification]
    NOTIF --> MAIL[Mailpit - dev SMTP]

    subgraph Platform
      EUR[Eureka]
      PROM[Prometheus] --> GRAF[Grafana]
      TEMPO[Tempo - traces]
      LOKI[Loki - logs]
    end
```

**Order saga (choreography over Kafka)**

```
OrderCreated ─▶ Inventory reserves stock ─▶ StockReserved ─▶ Payment ─▶ PaymentCompleted ─▶ Order CONFIRMED ─▶ Notification
                         └▶ StockRejected ─▶ Order REJECTED            └▶ PaymentFailed ─▶ Inventory releases stock ─▶ Order CANCELLED
```

---

## 3. Milestones

One GitHub **milestone** per phase. Each bullet becomes one **issue** (and
usually one PR). Estimates assume ~10 h/week.

### M0 — Foundation & hygiene (≈1.5 weeks) — *do this first*

Why before the gateway: every later PR needs CI to be meaningful, and the
leaked password (G1) is urgent.

- [ ] **Rotate the MySQL root password now** (owner, manually). Move all secrets to environment variables (`${DB_PASSWORD}`), add `.env.example`, git-ignore `.env`. Optional: purge history with `git filter-repo` (rotation is what actually matters).
- [ ] Enable GitHub secret scanning + push protection, Dependabot alerts.
- [ ] `docker-compose.yml` for infrastructure: MySQL, Kafka (KRaft), Kafka UI. Spring profiles `local` and `docker`.
- [ ] Remove build-time coupling (G2): move shared contracts into `base` (rename to `common-contracts`), `order` stops depending on `inventory`/`product`.
- [ ] Fix the command-line build (G14): `base` becomes a plain library jar. Clean the build (G12): Maven wrapper, BOM-managed versions, delete archetype leftovers.
- [ ] Repo process files: PR template, issue templates (feature / bug / task), `CODEOWNERS`, labels, `CONTRIBUTING.md` (branch + commit conventions).
- [ ] CI workflow #1: `mvn -B verify` on every PR and push to `main`.
- [ ] Turn on branch protection for `main` (see §4).

### M1 — API Gateway (≈1 week)

- [ ] New `api-gateway` module: Spring Cloud Gateway (`spring-cloud-starter-gateway-server-webflux`), Eureka client, `lb://` routes.
- [ ] One public entry point `:8080`; services no longer called directly from outside.
- [ ] RESTful resource paths (G11): `/api/v1/products`, `/api/v1/inventory`, `/api/v1/orders` with proper verbs and status codes.
- [ ] Central CORS at the gateway; remove `@CrossOrigin` from controllers (G6).
- [ ] Global error format (`ProblemDetail`), request-ID header propagated to services.

### M2 — API security with Keycloak (≈2 weeks)

- [ ] Keycloak in compose with a committed realm export (`inventory-realm`), clients `gateway`, `frontend` (public + PKCE), `order-service` (client credentials).
- [ ] Roles: `ADMIN`, `STAFF`, `CUSTOMER`.
- [ ] Gateway as OAuth2 resource server (JWT validation) + token relay.
- [ ] Each service also a resource server (defence in depth) with `@PreAuthorize` rules per endpoint.
- [ ] Service-to-service calls (`order` → `inventory`/`product`) authenticated.
- [ ] Input validation (`jakarta.validation`) on all DTOs; restrict Kafka trusted packages (G5).
- [ ] Rate limiting at the gateway (Redis `RequestRateLimiter`).
- [ ] Lock down Actuator: only `health`, `info`, `prometheus` exposed.

### M3 — Monitoring: Prometheus + Grafana (≈1.5 weeks)

- [ ] Micrometer + `/actuator/prometheus` in every service and the gateway.
- [ ] Prometheus in compose, discovering targets through Eureka.
- [ ] Grafana with provisioned dashboards (committed as JSON): JVM, HTTP latency/error rate per route, Kafka consumer lag, business metrics (orders created/rejected).
- [ ] Alert rules: service down, high 5xx rate, consumer lag, low stock.
- [ ] Distributed tracing (Micrometer Tracing → OpenTelemetry → Tempo) linked from Grafana.
- [ ] Centralised logs (Loki), JSON logs with trace IDs. *(stretch)*

### M4 — Core domain correctness & testing (≈3 weeks)

- [ ] Generated IDs, order status lifecycle (`PENDING → CONFIRMED / REJECTED / CANCELLED`), timestamps (G4).
- [ ] Flyway migrations replace `ddl-auto=update` (G9).
- [ ] Transactional outbox: order + event saved in one transaction, published afterwards (G3).
- [ ] **Real stock deduction:** Inventory reserves/releases stock from events, idempotent consumer (processed-event table), optimistic locking (`@Version`), dead-letter topic.
- [ ] Resilience4j: timeouts, retries, circuit breakers on WebClient calls (G8); fix `assert`/`println` (G7).
- [ ] Pagination, sorting, search on list endpoints.
- [ ] OpenAPI docs (springdoc) per service, aggregated at the gateway.
- [ ] Tests: JUnit 5 + Mockito unit tests, Testcontainers integration tests (MySQL, Kafka), JaCoCo coverage gate (start at 60 %, raise later) (G10).

### M5 — New services & order saga (≈4 weeks)

- [ ] **Customer service:** profiles and addresses keyed by Keycloak user ID (`sub`); customers see only their own orders.
- [ ] **Payment service (mock):** consumes `StockReserved`, randomly/configurably succeeds or fails, emits `PaymentCompleted` / `PaymentFailed`.
- [ ] Saga compensation: payment failure releases stock and cancels the order.
- [ ] **Notification service:** consumes order/stock events, sends emails through Mailpit (dev SMTP), low-stock alerts to `STAFF`.
- [ ] Event contracts versioned in `common-contracts`; contract tests between producer and consumer.

### M6 — Frontend: React + TypeScript (≈5–6 weeks)

- [ ] `frontend/` in the same repo (monorepo): Vite, React, TypeScript, React Router, TanStack Query, UI kit (MUI or shadcn/ui).
- [ ] Login via Keycloak (Authorization Code + PKCE, `react-oidc-context`); role-based navigation.
- [ ] API client generated from the gateway's OpenAPI spec.
- [ ] Pages: dashboard (KPIs, low stock), products, inventory, orders (status timeline), customers, my orders (customer view), admin.
- [ ] Tests: Vitest + React Testing Library; Playwright end-to-end against the compose stack.
- [ ] Served by an nginx container in compose.

### M7 — Release & polish (≈1.5 weeks)

- [ ] Dockerfiles for every service (layered jars, non-root user); images pushed to GitHub Container Registry on release.
- [ ] Full stack: `docker compose up` brings up everything with seed data.
- [ ] Semantic versioning, tags and generated changelog (release-please); first release `v1.0.0`.
- [ ] OWASP ZAP baseline scan against the running gateway in CI.
- [ ] README, architecture docs, screenshots / demo video.
- [ ] *(Stretch)* deploy to a cloud VM for a live demo URL.

**Total: ≈20 weeks at ~10 h/week.** Adjust around exams — milestones are
independent units, so pausing between them is safe.

---

## 4. GitHub workflow

### Branching and commits

- **GitHub Flow:** `main` is protected and always green. All work happens on short-lived branches:
  `feat/<issue#>-short-name`, `fix/...`, `chore/...`, `docs/...`, `ci/...`.
- **Conventional Commits** (`feat:`, `fix:`, `chore:`, `docs:`, `test:`, `ci:`, `refactor:`), which also drive the changelog.
- **Squash merge** so each PR is one clean commit on `main`.

### Planning

- Milestones = M0 … M7 above. Issues = the checklist items, labelled `type:*`, `area:*`, `priority:*`.
- A GitHub Projects board: Backlog → Ready → In progress → In review → Done.
- Every PR says `Closes #<issue>` so the board updates itself.

### How we work together on a PR

1. You pick (or approve) the next issue.
2. I create the branch, implement, run the build/tests locally, push, and open a PR with: what changed, why, how it was tested, risks, screenshots/logs where useful.
3. CI runs (build, tests, security checks).
4. **You review** on GitHub and either request changes (I address them on the same branch) or approve.
5. **You merge.** I never merge PRs and never push to `main`.

**Approval model — decided: Option A (owner merges).** GitHub does not let a PR's
author approve their own PR, and PRs are opened with the owner's `gh` login. So
branch protection requires a PR, passing checks and resolved conversations, with
*no* required approval count. Only the owner merges, so the merge click is the
authorization. (Option B — a separate bot account plus "Require 1 approval" — can
be adopted later without changing anything else.)

### Branch protection for `main` (ruleset)

- Require a pull request before merging (0 required approvals — see above).
- Require status checks: `build`, `codeql`, `dependency-review`, `gitleaks` (and `frontend` from M6).
- Require conversation resolution; require linear history; block force pushes and deletions.
- Do not allow bypassing.

---

## 5. Automated security & quality checks

All free for public repositories.

| Check | Tool | When | Blocks merge? |
| --- | --- | --- | --- |
| Build + unit/integration tests | GitHub Actions, Maven, Testcontainers | every PR / push | Yes |
| Static analysis (SAST) | CodeQL (Java, later JS/TS) | every PR / push + weekly | Yes on high severity |
| Vulnerable dependencies (new) | `actions/dependency-review-action` | every PR | Yes on high/critical |
| Vulnerable dependencies (existing) | Dependabot alerts + update PRs (Maven, npm, Actions, Docker) | continuously, weekly PRs | Reviewed like any PR |
| Secrets | GitHub push protection + gitleaks | every push | Yes |
| Container images & config | Trivy (image + filesystem/IaC) | from M7 on image builds | Yes on critical |
| Code quality & coverage | JaCoCo gate (optional: SonarCloud quality gate) | every PR | Yes once enabled |
| Running-app scan (DAST) | OWASP ZAP baseline | M7, nightly/release | Report only |
| SBOM | CycloneDX Maven plugin | release | No |

Workflow hardening: actions pinned to commit SHAs, `permissions:` minimised per job, no secrets exposed to PRs from forks.

---

## 6. Definition of Done (every PR)

- Linked issue, conventional-commit title, PR template filled in.
- Builds and all checks green; new logic has tests.
- No secrets, no new high/critical vulnerabilities.
- Config through environment variables; README/docs updated when behaviour changes.
- Reviewed and merged by the owner.

---

## 7. Immediate next steps

1. **You:** change the MySQL root password today (and anywhere else you reused it).
2. **You:** run `gh auth login` in a terminal so I can create issues, milestones and PRs.
3. ~~Choose Option A or B for approvals~~ — **Option A chosen** (§4).
4. **Me:** create milestones M0–M7 and the M0/M1 issues on GitHub.
5. **Me:** first PR — `chore: M0 foundation` (secrets externalised, `.env.example`, this roadmap, PR/issue templates, CI build). You review and merge it, then enable branch protection with the `build` check.
