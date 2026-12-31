# Trim

Trim is a URL shortener built with **Java 21, Spring Boot and PostgreSQL**. Create a short link and QR code without signing up. Guest links expire after 30 days by default.

With an account, you can choose custom aliases, set expiry dates, make links private and export click reports as CSV. Administrators can moderate links and manage accounts.

[Dashboard](docs/dashboard.png) · [Deployment guide](docs/deployment.md) · [Benchmarks](docs/performance.md)

<p>
  <img src="docs/desktop.png" width="72%" alt="Trim homepage with the URL form on desktop">
  <img src="docs/mobile.png" width="23%" alt="Trim homepage on mobile">
</p>

## Run locally

Install Docker with Compose v2. From the project root, create `.env` **once**. If you already have one, keep it and skip to startup. Keep the generated database password private. See [.env.example](.env.example) for optional settings.

**Windows PowerShell**

```powershell
$db = [guid]::NewGuid().ToString('N')
@("DB_PASSWORD=$db","TRIM_PUBLIC_BASE_URL=http://localhost:3000","TRIM_SECURE_COOKIE=false") | Set-Content -Encoding ascii .env
```

**Linux or macOS**

```sh
printf 'DB_PASSWORD=%s\nTRIM_PUBLIC_BASE_URL=http://localhost:3000\nTRIM_SECURE_COOKIE=false\n' "$(openssl rand -hex 24)" > .env
```

**Start Trim**

```sh
docker compose up -d --build --wait
```

Open [localhost:3000](http://localhost:3000) and shorten a URL. Run `docker compose down` to stop Trim and keep your data.

If port 3000 or 5432 is busy, change the host port in [compose.yaml](compose.yaml). For example, `127.0.0.1:8081:3000` also requires `TRIM_PUBLIC_BASE_URL=http://localhost:8081` in `.env` so generated links work.

## Distributed mode

The default setup runs one app instance. To switch to three replicas behind Nginx, use the same `.env` and database. If you changed the app port, set `TRIM_PORT` to match it.

```sh
docker compose down
docker compose -f compose.distributed.yaml build trim1
docker compose -f compose.distributed.yaml up -d --wait --wait-timeout 360
```

```mermaid
flowchart LR
  Browser --> Nginx --> App["Spring Boot × 3"]
  App --> Redis
  App --> DB[(PostgreSQL)]
  App --> Kafka --> Worker["Analytics worker"] --> DB
```

Stop the cluster with `docker compose -f compose.distributed.yaml down`.

Trim checks privacy and expiry in PostgreSQL on every redirect, even when Redis has a cached destination. It saves the click before redirecting. A Kafka consumer uses the event ID to prevent duplicate counts on retries.

[Request diagrams](docs/architecture.md) · [Database design](docs/database.md) · [Scaling limits](docs/system-design.md)

## API and testing

- Create a link with `POST /api/v1/urls`. Follow it at `/s/{code}` or download its QR code at `/s/{code}/qr`.
- For writes, keep the session cookie and send the token from `GET /api/v1/auth/csrf` in `X-CSRF-TOKEN`. Refresh it after login.
- Run `./mvnw verify` on Linux or macOS, or `.\mvnw.cmd verify` in PowerShell. Tests require JDK 21 and Docker. See [verification notes](docs/verification.md) and [CI commands](.github/workflows/verify.yml).

In a [local k6 test](docs/performance.md) with eight virtual users, the cluster handled 749 redirects with zero HTTP errors and a 99.6% cache hit rate. The homepage scored 100 in all four Lighthouse categories in the mobile and desktop [baseline audits](docs/performance.md#lighthouse-lab-results).

## Deployment

GitHub Pages hosts the project showcase. Render runs the application with PostgreSQL. Follow the [deployment guide](docs/deployment.md) and review the [security checklist](docs/security.md) before going public.
