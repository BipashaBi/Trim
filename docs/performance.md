# Trim performance measurements

## Lighthouse lab results

Three navigations per route per device profile, using a packaged Spring Boot JAR and PostgreSQL on localhost. Lighthouse 12.6.1 ran in headless Chromium. Sessions were established through real registration and login. Owner routes kept storage and could reuse the static assets from sign-in. They used a newly created account with empty reports. Filled charts, a long destination and edit controls were exercised separately by Playwright.

Thresholds use the median of each category. Performance must be at least 95. Accessibility, best practices and public SEO must be 100. Login, registration and owner pages intentionally use noindex. Lighthouse reports 66 for their SEO. The audit is retained, and only the landing page has an SEO assertion. The values below are laboratory measurements. No field INP, user population, uptime or production service-level claims are implied.

| Device | Page | Performance | Accessibility | Best practices | SEO | FCP ms | LCP ms | TBT ms | CLS | Bytes |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mobile | landing | 100 | 100 | 100 | 100 | 996.4 | 1120.3 | 0.8 | 0 | 9956 |
| mobile | login | 100 | 100 | 100 | noindex | 999.1 | 999.1 | 0 | 0 | 8474 |
| mobile | register | 100 | 100 | 100 | noindex | 1022.6 | 1022.6 | 0 | 0 | 8536 |
| mobile | dashboard | 100 | 100 | 100 | noindex | 657.6 | 672.6 | 0 | 0 | 2477 |
| mobile | links | 100 | 100 | 100 | noindex | 668.2 | 703.7 | 20.5 | 0 | 2216 |
| mobile | analytics | 99 | 100 | 100 | noindex | 728.3 | 751.8 | 149 | 0 | 2372 |
| desktop | landing | 100 | 100 | 100 | 100 | 305.3 | 305.3 | 0 | 0 | 9958 |
| desktop | login | 100 | 100 | 100 | noindex | 425.2 | 425.2 | 0 | 0 | 8478 |
| desktop | register | 100 | 100 | 100 | noindex | 315.7 | 315.7 | 0 | 0 | 8534 |
| desktop | dashboard | 100 | 100 | 100 | noindex | 215.1 | 227.1 | 0 | 0 | 2474 |
| desktop | links | 100 | 100 | 100 | noindex | 202.7 | 202.7 | 0 | 0 | 2216 |
| desktop | analytics | 100 | 100 | 100 | noindex | 197.3 | 201.2 | 0 | 0 | 2376 |

The mobile landing page's first run transferred 3,417 bytes for HTML, 3,950 for CSS, 1,602 for JavaScript and 1,081 for the SVG. This is below the requested budgets. Spring enables compression and content-hashed URLs. The small local stylesheet is loaded normally. There is no separate critical CSS extractor or asset minification build. All measured median LCP, FCP, TBT and CLS values met their respective targets. Individual runs varied. Mobile Analytics had a 149 ms median TBT, close to 150 ms, and warrants monitoring.

The raw HTML and JSON reports are saved in `reports/lighthouse/mobile` and `reports/lighthouse/desktop`. The median files are tracked by Git. Full audit files accompany the download and are produced as CI artifacts. Review the landing result with `landing-1.html`. Run `npm run lighthouse:all` with the application running. Set CHROME_PATH when using a local Chrome installation instead of Playwright's Chromium. The audit script checks the final route and HTTP result before accepting a run. An early report naming issue caused the CLI to discover no mobile inputs. The saved runs were loaded again using numeric LHCI filenames. Both assertion checks processed six URLs and eighteen navigations.

## Browser and accessibility checks

Playwright ran registration, login, creation, privacy, navigation, QR downloads, reporting, exports, editing, deletion and administrative page access. Widths were 320, 360, 375, 390, 414, 768, 1024, 1280, 1440 and 1920 CSS pixels. Document width stayed within the viewport on the tested pages. The Chromium tests also ran axe-core WCAG A/AA rules and a clipboard assertion. Browser checks exercise Tab, Enter and Escape. Automated testing cannot certify all WCAG 2.2 AA requirements.

## Load test procedure

k6 v2.4.0 ran on the same Linux cloud machine as the services. The host exposed AMD EPYC 7763 CPUs with a two-core container quota and 8 GiB memory limit. The small shared machine, Docker VFS driver, short test duration and local client affect the results. Use an isolated test environment only. These commands generate real links and clicks.

```sh
export TRIM_GUEST_LIMIT=100000 TRIM_USER_LIMIT=100000 TRIM_REDIRECT_LIMIT=100000
docker compose -f compose.distributed.yaml up -d --wait --wait-timeout 360
MODE=hot DURATION=10s REPORT=reports/k6/cluster-warmup.json k6 run tests/performance/load.js
node tests/performance/metrics.cjs > reports/k6/before.json
for mode in hot cold create; do
  MODE=$mode REPORT=reports/k6/cluster-$mode.json k6 run tests/performance/load.js
  node tests/performance/metrics.cjs > reports/k6/after-$mode.json
done
unset TRIM_GUEST_LIMIT TRIM_USER_LIMIT TRIM_REDIRECT_LIMIT
docker compose -f compose.distributed.yaml up -d --wait --wait-timeout 360
```

The metrics script requires operator variables exported in the shell. Repeat the same k6 commands against the single development JAR with limits exported before JVM startup. Use TRIM_CACHE_SECONDS=0 when isolating the cost of URL caching in a distributed deployment. A restart is required to change configuration.

Hot means repeated visits to one freshly created link. Cold creates a fresh link for every visit, so iteration throughput includes prerequisite creations but reported latency measures redirects. Create measures session-protected guest POSTs. The script validates Location without following external sites. Counts exclude setup and CSRF requests. Errors are incorrect responses, including failures at the creation prerequisite. Eight virtual users ran each case. Rates come from k6's custom operation counter. Cache ratio uses per-replica Micrometer hits divided by hits plus misses, measured between snapshots.

## Observed k6 results

The labels count web JVMs. The distributed configuration also ran one separate consumer. All rows use eight virtual users. Durations include setup and in-flight completion time. The configured measurement interval was 15 seconds except for a 10-second distributed warm-up.

| Workload | Elapsed s | Operations | Ops/s | p50 ms | p95 ms | p99 ms | Errors | URL cache hit ratio |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [One JVM · initial redirects](../reports/k6/dev-hot.json) | 15.43 | 524 | 33.96 | 153.17 | 723.76 | 1329.87 | 0.00% | None |
| [One JVM · warm redirects](../reports/k6/dev-warm.json) | 15.09 | 1676 | 111.06 | 40.88 | 214.64 | 670.03 | 0.00% | None |
| [One JVM · creation](../reports/k6/dev-create.json) | 15.07 | 1723 | 114.32 | 63.73 | 154.18 | 297.80 | 0.00% | N/A |
| [Three JVMs · warm-up](../reports/k6/cluster-warmup.json) | 12.14 | 233 | 19.20 | 201.78 | 1005.91 | 4099.82 | 0.00% | 99.57% |
| [Three JVMs · hot redirects](../reports/k6/cluster-hot.json) | 15.73 | 749 | 47.62 | 131.95 | 317.81 | 485.46 | 0.00% | 99.60% |
| [Three JVMs · cold redirects](../reports/k6/cluster-cold.json) | 15.32 | 334 | 21.80 | 167.03 | 309.91 | 377.14 | 0.00% | 0% |
| [Three JVMs · creation](../reports/k6/cluster-create.json) | 15.10 | 940 | 62.26 | 108.87 | 258.02 | 311.04 | 0.00% | N/A |

In the hot distributed interval Nginx routed 249, 250 and 250 requests to the three replicas. Micrometer counters increased by 746 hits and three misses. The cold interval produced 334 misses and zero hits. The corresponding snapshots are in [reports/k6](../reports/k6/). The queue drained to zero after the run.

The warmed development process delivered 111.06 redirects/s with synchronous PostgreSQL aggregation and no Redis. Three web replicas, Nginx, Redis and asynchronous Kafka aggregation delivered 47.62 redirects/s on the same machine. The latter configuration competes for two CPU cores and still checks PostgreSQL and writes the outbox on every redirect. This comparison changes several variables together. It cannot attribute the difference to Redis or Kafka alone and does not demonstrate a scaling gain. Separate clients, dedicated hosts, repeated longer trials and a fixed-topology cache toggle would be needed for capacity planning.

## Variance and verification boundaries

The first desktop login navigation had 166.7 ms TBT and the third mobile Analytics run had 189 ms. Both exceeded the per-run target. Their three-run medians were 0 and 149 ms. Other builds and tests shared the host during collection, so CPU contention is a plausible contributor. No causal attribution was established. All category medians met their gates. These reports apply to the packaged UI under the development infrastructure profile. They do not measure a public TLS deployment. A later update replaced an unsupported glyph with an SVG in the post-creation result, which is hidden on the audited landing route.
