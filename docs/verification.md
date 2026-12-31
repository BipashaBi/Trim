# Trim implementation and verification record

| Phase | Decision and verification |
| --- | --- |
| 1. Foundation | Maven Wrapper and a Spring Boot JAR serve the Thymeleaf landing page. Run the Playwright guest and no-script tests. Inspect the desktop and mobile screenshots. |
| 2. PostgreSQL | Flyway V1 sets up six tables. The database was checked first inside a rolled-back DDL session and again by Flyway on fresh test containers. Hibernate validates the entities. |
| 3. Creation | SecureRandom supplies Base62 candidates. The unique key owns conflict resolution. DatabaseTest races eight aliases and forces fresh-transaction retries. |
| 4. Authentication | BCrypt, session rotation, CSRF and access checks apply to forms and API. Registration, login, logout, forbidden writes and private redirects are covered. A missing encoder bean during initial wiring was corrected before verification. |
| 5. Dashboards | SQL projections supply owner and administrator pages. Playwright edits a long destination, downloads a QR PNG, exports CSV, checks counts, deletes a link and visits protected pages. |
| 6. Shared state | DistributedTest checks expired and stale cached values, privacy transitions and invalidation. The cluster script exercises the shared sliding window and checks Retry-After. Allow old IP quota windows to expire between tests. |
| 7. Delivery | Real Kafka and PostgreSQL containers verify asynchronous ingestion. DatabaseTest sends 80 deliveries of 40 distinct IDs. The cluster script stops the broker and observes the pending event and subsequent aggregate. |
| 8. Distribution | Validate both Compose files. The cloud computer uses a small VFS Docker filesystem. The verification run flattened downloaded database and broker layers and mounted the packaged JAR and Temurin runtime read-only across the four processes. The checked-in Compose uses normal images. A proxy intercepted the first loopback probes, so the container health check explicitly uses direct loopback. |
| 9. Browser tests | Chromium, Firefox and WebKit each ran four workflows. Firefox needed a writable profile and a runner permitting browser processes. WebKit needed extra shared libraries. The tests ran against a real PostgreSQL-backed application with disposable accounts. |
| 10. Accessibility and performance | Automated axe and keyboard checks accompany three Lighthouse navigations per page and profile. Mobile navigation begins collapsed with a no-script fallback. CI assertions use the median. See the performance notes for the scope. |
| 11. Load and handoff | k6 validates HTTP statuses and actual Location headers. Inspect the raw measurements, scripts and limitations before using figures in a portfolio. |

## Reproduction

Use the [README](../README.md) for the build, environment and start commands. Start the distributed stack with ordinary limits. Export the local administrator variables for moderation checks. Only run the following against a disposable local cluster because it explicitly stops and restarts infrastructure.

```sh
CHECK_LIMIT=1 OUTAGES=1 node tests/cluster.cjs
node tests/performance/metrics.cjs
```

The cluster script uses the default Compose file. For additional local overrides set TRIM_COMPOSE_FILES to the comma-separated Compose paths. A first recovery check uncovered a brief interval when one web node still timed out on authenticated traffic after Redis restarted. The test now verifies repeated authenticated reads before assuming recovery. Anonymous redirects continued. A previous test's active IP quota also interfered with a repeated limit test. The script waits for the remaining guest window to expire before checking ten successful creations and one refusal.

## Remaining checks

The GitHub Actions workflow has not been executed by GitHub in this workspace. A clean deployment with the unmodified images and a real TLS terminator is still recommended. A full manual WCAG review, physical device testing, high-zoom inspection and field telemetry are outside the automated evidence. Operationally, verify monitoring alerts and dead-letter replay before using this as a public service.

## Final checks

A keyboard walkthrough in Chromium at 640 × 450 CSS pixels with 2× device scale used Tab, Enter and Escape to inspect the skip link, mobile menu, sign-in focus ring, URL form and Copy button. No horizontal overflow appeared. This approximates the layout on a 1280 × 900 screen at 200% zoom. A missing diagonal arrow glyph on the result was replaced by inline SVG. A fresh Docker build passed its readiness probe, and a separate ZXing decode of a downloaded 384 × 384 PNG matched the generated short link. This check used the final application image with the existing PostgreSQL test service.

The full Maven suite passed before source formatting and the post-creation icon adjustment. The application was subsequently recompiled and repackaged. The distributed cluster ran the same Java logic with a shared read-only JRE and JAR mount to keep Docker VFS within the disk quota. The complete unmodified distributed image layout was not exercised on this machine.

## Deployment update

The [deployment guide](deployment.md) describes the Pages and Render configuration. Checks for this update used a local PostgreSQL database and sample public URLs.

- All 21 tests in DomainTest, ClicksTest and RateLimiterTest passed. Five Chromium workflows passed, including a fresh request that checks the complete homepage, session cookie and CSRF token, metadata, share image and sitemap.
- The showcase passed the Chromium layout checks at 11 widths from 320 to 1920 pixels, keyboard gallery navigation and automated axe checks for a GitHub project URL and a custom domain.
- Each homepage scored 100/100 in one local Lighthouse 12.6.1 SEO run. See [scored audit results](../reports/seo.json). The original multi-category reports and k6 data describe the earlier baseline.
- Both Compose configurations validated. Actionlint checked both workflows and the Render blueprint passed Render’s JSON schema. The local Docker build used temporary proxy trust settings supplied through BuildKit secrets. The production-profile container passed readiness, cookie, verification tag, sitemap, link creation and redirect checks with PostgreSQL.
- These checks exclude live GitHub Actions execution, public deployment, external database connectivity and Google indexing. The cross-browser and distributed suites remain in CI.
