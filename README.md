# Trim

Trim turns a long HTTP(S) destination into a short, shareable URL with controlled access, expiry and click reporting. Its design addresses two different workloads. Creation needs a unique name even when multiple writers race. Redirection needs a current access decision even when cached data is stale.

**[Publish Trim on GitHub Pages and Render](docs/deployment.md)** · [Desktop showcase](docs/showcase.png) · [Mobile showcase](docs/showcase-mobile.png)

GitHub Pages hosts the project tour and benchmarks. The Spring Boot service creates links, handles redirects and saves data in PostgreSQL. The showcase works independently and adds an **Open Trim** button when you configure the service URL.

![Trim desktop homepage](docs/desktop.png)

<p><img src="docs/mobile.png" width="245" alt="Trim on mobile with a stacked URL form"> <img src="docs/dashboard.png" width="650" alt="Trim owner dashboard after a browser test recorded one real redirect"></p>

## What works

- Guests shorten public links, copy them, open destinations and download QR codes. The default expiry is 30 days. The form also works without JavaScript.
- Owners choose optional aliases, UTC expiry and privacy. They can edit, disable, delete, search, filter, sort and page through links. Export links or daily counts as CSV.
- Analytics uses real redirects. Inspect lifetime, today, last seven and last thirty days, a chart and table, top links, device categories, browser families and referring domains.
- Administrators moderate codes, review accounts, disable access and inspect platform totals, audit entries and health. Private destinations stay owner-only.

Java 21 · Spring Boot 3.5.16 · MVC · Thymeleaf · JPA/Hibernate · JDBC · Validation · Spring Security and Session · Flyway · PostgreSQL · Redis · Kafka · Actuator · Micrometer · ZXing · Nginx · Docker Compose. The UI uses local SVG, CSS and a JavaScript module without a frontend runtime framework.

## Run locally

Use Docker with Compose v2 and ports 3000 and 5432 available. The image builds the application from source. For development outside Docker, use JDK 21 and the included Maven Wrapper. Use Node 22+ for the showcase build and browser checks. Run these commands in the directory containing `pom.xml`. Generate the local configuration **once** for a fresh database. Keep the same database credential on subsequent starts. Never commit `.env`.

### Linux and macOS

```sh
printf 'DB_PASSWORD=%s\nTRIM_PUBLIC_BASE_URL=http://localhost:3000\nTRIM_SECURE_COOKIE=false\n' "$(openssl rand -hex 24)" > .env
docker compose up -d --build --wait
curl -fsS http://localhost:3000/actuator/health/readiness
```

### Windows PowerShell

```powershell
$db = [guid]::NewGuid().ToString('N')
@("DB_PASSWORD=$db","TRIM_PUBLIC_BASE_URL=http://localhost:3000","TRIM_SECURE_COOKIE=false") | Set-Content -Encoding ascii .env
docker compose up -d --build --wait
Invoke-RestMethod http://localhost:3000/actuator/health/readiness
```

Open [Trim](http://localhost:3000/). For a local administrator, append `TRIM_ADMIN_EMAIL` and a randomly generated `TRIM_ADMIN_PASSWORD` (14–72 bytes) to the file before first start. Use an unused email. The operator bootstrap never promotes an existing account. Remove both variables once provisioned. Registration creates regular users only.

For an IDE loop, run `docker compose up -d --wait db` alone. Export the variables from the local configuration into the Java process. With the generated file, Bash can use `set -a; . ./.env; set +a` and PowerShell can use `Get-Content .env | ForEach-Object { $k,$v = $_ -split '=',2; Set-Item "Env:$k" $v }`. Start with `./mvnw spring-boot:run` or `.\mvnw.cmd spring-boot:run`. Development uses in-process quota windows, servlet sessions, database lookups and synchronous click aggregation.

### Distributed mode

Keep the same environment file. Stop any IDE process first. These commands work in either shell.

```sh
docker compose down
docker compose -f compose.distributed.yaml build trim1
docker compose -f compose.distributed.yaml up -d --wait --wait-timeout 360
docker compose -f compose.distributed.yaml ps
```

Use the same [public origin](http://localhost:3000/). Stop with `docker compose -f compose.distributed.yaml down`. Keep volumes to retain records. Rebuild the image after source changes. Both profiles share the named PostgreSQL volume. Drain pending events before switching back to development.

## Configuration

| Variable | Default or purpose |
| --- | --- |
| DB_PASSWORD | Required database credential |
| TRIM_PUBLIC_BASE_URL | Public HTTP(S) origin, required for distributed mode. Never derived from request Host |
| TRIM_GOOGLE_SITE_VERIFICATION | Optional Search Console verification token for the app homepage |
| PORT, RENDER_EXTERNAL_URL | Listening port and fallback public HTTPS origin in prod |
| TRIM_SECURE_COOKIE | Defaults to true in distributed mode. Override only on isolated local HTTP |
| TRIM_ADMIN_EMAIL, TRIM_ADMIN_PASSWORD | Optional initial administrator |
| TRIM_CODE_LENGTH, TRIM_GUEST_DAYS | Seven characters and 30 days |
| TRIM_GUEST_LIMIT, TRIM_USER_LIMIT, TRIM_REDIRECT_LIMIT | 10, 100 and 600 per minute |
| TRIM_CACHE_SECONDS | 300, capped at remaining life. Zero bypasses the mapping cache |
| SPRING_DATASOURCE_URL, SPRING_DATASOURCE_USERNAME | JDBC URL and database user |
| REDIS_HOST, KAFKA_BOOTSTRAP_SERVERS | Default Compose hosts redis and kafka on 9092 |
| TRIM_PORT | Nginx host port, defaults to 3000. Update the public origin too |
| SPRING_PROFILES_ACTIVE | dev by default, prod for the single Render service, distributed on web nodes, distributed,worker with TRIM_CONSUMER=true on the listener |

Use environment variables directly with Java. Compose passes its declared variables to containers. For production, terminate TLS, enable secure cookies and review [security and limitations](docs/security.md).

## System design

```mermaid
flowchart LR
  Browser --> N[Nginx]
  N --> A[Trim 1]
  N --> B[Trim 2]
  N --> C[Trim 3]
  A & B & C --> R[(Redis)]
  A & B & C --> P[(PostgreSQL and outbox)]
  A & B & C --> K[Kafka]
  K --> D[Trim consumer]
  D --> P
  D --> T[Dead letters]
```

```mermaid
erDiagram
  USERS o|--o{ SHORT_URLS : owns
  SHORT_URLS ||--o{ CLICK_EVENTS : records
  SHORT_URLS ||--o{ DAILY_URL_STATISTICS : summarizes
  USERS o|--o{ AUDIT_LOGS : acts
  OUTBOX_EVENTS {
    uuid event_id PK
    text payload
    timestamptz created_at
  }
  USERS {
    bigint id PK
    varchar email UK
    varchar role
  }
  SHORT_URLS {
    bigint id PK
    bigint owner_id FK
    varchar short_code UK
    bigint version
  }
  CLICK_EVENTS {
    uuid event_id PK
    bigint short_url_id FK
  }
  DAILY_URL_STATISTICS {
    bigint id PK
    bigint short_url_id FK
    date event_date
  }
```

The cache holds only versioned public mappings. Every redirect reads the database access guard. This trades a database trip for current privacy and expiry checks. The distributed path commits an outbox row before returning 302. A publisher sends to `url-click-events`. The consumer group deduplicates by UUID and increments UTC day counts transactionally. See [creation and redirect sequence diagrams](docs/architecture.md), [database decisions](docs/database.md) and [interview guide](docs/learning-guide.md).

The default random space is 62⁷. A unique constraint decides races. Generated names get six attempts in separate transactions. Custom aliases use 3–32 ASCII letters, digits, underscores or hyphens with case-insensitive system reservations. A database sequence encoded in Base62 removes random collisions but reveals ordering and requires coordinated allocation. A Snowflake-style ID combines timestamp, worker ID and counter. It requires worker assignment and handling clock rollback, and usually yields longer codes.

### Creation and redirection

```mermaid
sequenceDiagram
  participant B as Browser
  participant W as Trim MVC
  participant R as Rate limiter
  participant P as PostgreSQL
  B->>W: POST /api/v1/urls with CSRF
  W->>R: Atomically reserve a slot
  R-->>W: Allowed or Retry-After
  W->>W: Validate destination, permissions and expiry
  loop Up to six generated candidates
    W->>P: Insert link and audit in fresh transaction
    P-->>W: Commit or unique conflict
  end
  W-->>B: 201 with configured origin or conflict
```



```mermaid
sequenceDiagram
  participant B as Browser
  participant W as Trim
  participant P as PostgreSQL
  participant R as Redis
  participant K as Kafka
  participant C as Consumer
  B->>W: GET /s/code
  W->>P: Read access and version guard
  alt Authorized public link
    W->>R: Lookup public mapping
    opt Miss or stale entry
      W->>P: Fetch matching version
      W->>R: Cache with capped TTL
    end
  else Authorized private link
    W->>P: Fetch destination without cache
  end
  W->>P: Commit outbox event
  W-->>B: 302 no-store
  W->>K: Publish claimed events
  K-->>W: Broker acknowledgement
  W->>P: Delete acknowledged batch
  K->>C: Deliver to trim-analytics group
  C->>P: Deduplicate UUID and increment day atomically
```

## HTTP interface

Swagger UI is available to a signed-in administrator at [API documentation](http://localhost:3000/swagger-ui/index.html). The grouped specification is at `/v3/api-docs/trim`. Use session cookies and refresh the token from `GET /api/v1/auth/csrf` after login. Send it in `X-CSRF-TOKEN` for every mutation.

| Method | Route | Purpose |
| --- | --- | --- |
| POST | /api/v1/auth/register, /api/v1/auth/login, /api/v1/auth/logout | Register, establish or invalidate session |
| POST | /api/v1/urls | Create with originalUrl, optional alias, isPrivate and expiresAt |
| GET | /api/v1/urls | Owner list with q, filter, sort, zero-based page and size up to 100 |
| GET, PATCH, DELETE | /api/v1/urls/{id} | Inspect, change or soft-delete. PATCH accepts originalUrl, active, isPrivate, expiresAt and clearExpiry |
| GET | /s/{shortCode}, /s/{shortCode}/qr | Follow or download PNG |
| GET | /api/v1/urls/{id}/analytics, /api/v1/dashboard/statistics | Owner reports with days from 1 to 90 |
| GET | /api/v1/admin/urls, /api/v1/admin/users | Moderation and user lists |
| PATCH | /api/v1/admin/urls/{id}/status, /api/v1/admin/users/{id}/status | Set active true or false |
| GET | /export | Owner CSV. Supply days and optional id for daily data |

Example from the JavaScript console on a local Trim page, with a guest session

```js
const {token} = await (await fetch('/api/v1/auth/csrf')).json()
const response = await fetch('/api/v1/urls', {
  method: 'POST',
  headers: {'Content-Type':'application/json','X-CSRF-TOKEN':token},
  body: JSON.stringify({originalUrl:'https://github.com/BipashaBi'})
})
console.log(response.status, await response.json())
```

Creation returns 201. Invalid input returns 400, failed authentication 401, forbidden operations 403, unavailable codes 404, collisions 409, expired or disabled links 410 and exhausted quota 429 with Retry-After. Domain API errors use Problem Details.

## Verification

```sh
./mvnw -B verify
npm ci
npx playwright install --with-deps chromium firefox webkit
npm run test:pages
npm test
npm run lighthouse:mobile
npm run lighthouse:desktop
npm run lighthouse:all
k6 run tests/performance/load.js
```

Run browser and audit commands with a local server running. Start fresh test accounts on a disposable database. Export admin variables to include role tests. See [measured performance and verification](docs/performance.md) and [test output](reports/checks.txt). A GitHub Actions workflow repeats the checks on push and pull requests.

### Measured results

See [interview questions and three résumé bullets](docs/learning-guide.md) for a portfolio summary.

The original baseline verification run passed 25 Maven tests and 12 Playwright workflows across Chromium, Firefox and WebKit. The local cluster also passed the [Redis and Kafka recovery checks](reports/cluster.txt) and shared quota test. See the [phase-by-phase verification notes](docs/verification.md) for the Docker storage workaround.

| Lighthouse median | Performance | Accessibility | Best practices | Public SEO |
| --- | ---: | ---: | ---: | ---: |
| Mobile landing | 100 | 100 | 100 | 100 |
| Desktop landing | 100 | 100 | 100 | 100 |
| Mobile non-indexable routes | 99–100 | 100 | 100 | Excluded |
| Desktop non-indexable routes | 100 | 100 | 100 | Excluded |

Each profile included three runs of six pages. On the two-core test machine, k6 with eight virtual users measured 111.06 warmed redirects/s in development and 47.62 redirects/s in distributed mode. The latter recorded 99.60% mapping-cache hits and zero response errors. This is a combined topology comparison. See [performance](docs/performance.md) for latency distributions, browser conditions and limits.

## Directory guide

```text
trim/
├── src/main/java/com/bipasha/trim/
│   ├── TrimApplication.java
│   └── analytics, cache, config, domain, ratelimit, security, web
├── src/main/resources/
│   ├── db/migration, static, templates
│   └── application*.yml
├── src/test/java/com/bipasha/trim/
├── infrastructure/nginx.conf
├── tests/                 browser, cluster, load and audit scripts
├── reports/               measurements and audit output
├── docs/                  screenshots, design, security and interview notes
├── .github/workflows/verify.yml, pages.yml
├── scripts/  # showcase builder, social card and deployment checks
├── Dockerfile, compose.yaml, compose.distributed.yaml, render.yaml
└── pom.xml, mvnw, mvnw.cmd, package.json, lighthouserc.*.cjs
```

## Design limits and next steps

The cluster shares one database, broker and Redis node. Replicas scale the HTTP layer. They cannot remove contention on one hot daily counter. Before deploying publicly, add replicated infrastructure, email verification, recovery and abuse reporting. See the [system design review](docs/system-design.md) for capacity planning, the [verification record](docs/verification.md) for reproduction and the [learning guide](docs/learning-guide.md) for interview questions.

## Acknowledgment

Trim is an original implementation inspired by the SivaLabs [Spring Boot URL Shortener course](https://www.youtube.com/playlist?list=PLuNxlOYbv61gfJv1uTOFKAWig98e7fk_m) and its [reference repository](https://github.com/sivaprasadreddy/spring-boot-url-shortener). The course project requirements provided the educational starting point for guest expiry, ownership and click tracking.
