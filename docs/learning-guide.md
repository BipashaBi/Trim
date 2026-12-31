# Trim Java interview guide

## Follow a request

Start with `TrimApplication.main`. Spring Boot builds an application context, scans the package tree and starts embedded Tomcat. Environment variables override YAML configuration. Flyway applies migrations before Hibernate validates its mappings. Development excludes Redis, Spring Session and Kafka auto-configuration. Distributed mode runs the same JAR as three web replicas and a fourth process with an active Kafka listener.

**Dependency injection.** Spring creates singleton beans such as `Pages`, `LinkService` and `MappingCache` and supplies their constructor arguments. A Spring Data proxy implements `Links` at runtime. A unit test can substitute a code generator that always collides. Never store the current viewer in a singleton field because requests share that object.

**MVC.** Shorten a link with the browser network panel open. Security reads the session, validates CSRF on writes and checks access. MVC maps a request to a method. `Pages.shorten` handles form fields and returns a Thymeleaf view name. `Api.create` handles JSON and Spring serializes a record. Both use the same business logic. Thymeleaf escapes text. The landing script takes the server-rendered result and updates a live region. Without scripting, a normal form post renders the page.

**JPA and Hibernate.** JPA defines persistence contracts. Hibernate implements them. An entity loaded in a transaction is managed. On flush, dirty checking finds changes and the version column detects concurrent edits. Lazy associations defer queries until accessed. Dereferencing one collection per row can cause the N+1 problem. Trim keeps foreign keys as scalar IDs, maps reports directly from SQL and disables Open Session in View. Templates receive all data before rendering.

## Three experiments

### 1. Race for an alias

Run `DatabaseTest.concurrentAliasesAndGeneratedRetries`. Two writers can both see a name as free. The PostgreSQL unique index arbitrates inserts across processes. SQLSTATE 23505 signals a conflict. A custom alias returns 409. A generated code gets another candidate in a fresh transaction because PostgreSQL aborts the transaction containing the failed insert.

Seven independent Base62 draws yield 3,521,614,606,208 strings before reserved names. With one million occupied values, a new random candidate hits an existing value with probability about 0.0000284%. The probability of at least one collision over the history of a million insertions is about 13.2% by the birthday approximation. These answer different questions. Short codes are never authorization credentials.

### 2. Make a public link private

Inspect `LinkService.resolve`. A database projection checks ownership, state, version and expiration. A public cache hit avoids the destination query. Private requests skip the mapping cache. If an old loader repopulates Redis after invalidation, the next lookup sees a version mismatch. An already authorized request can finish during an edit. Strict serialization would cost more locking.

A striped lock per JVM lets waiting requests reuse the first loader's value. Different replicas can miss simultaneously. The guard costs a database trip. For small mappings, one indexed database read may beat a database guard plus Redis. Compare under the same load before assuming a cache improves throughput.

### 3. Interrupt delivery

Use the disposable cluster test. A publisher claims rows using `FOR UPDATE SKIP LOCKED`. Another instance can claim different rows. A crash after broker acknowledgement but before database commit may publish a duplicate. A consumer inserts the UUID with `ON CONFLICT DO NOTHING`. Only new UUIDs increment the day. Both writes commit together. An at-least-once transport can thus have an idempotent effect within retention.

Consumer groups share partitions. More consumers than partitions leaves some idle. A click counts a resolution attempt for which the service issues a redirect. It cannot establish that a person viewed the destination. Headers may be missing or inaccurate.

## Interview questions and answers

1. **Why 302?** The mapping or access can change. A permanent redirect might bypass Trim. The response uses no-store.
2. **Why BCrypt?** A salted password hash has a tunable verification cost. Trim uses cost 12 and checks UTF-8 input against BCrypt's 72-byte limit.
3. **Where does a transaction start?** Spring proxies wrap calls to transactional methods. Same-object calls bypass proxy interception. On the synchronous path `Clicks.record` already supplies an enclosing transaction.
4. **How do two simultaneous clicks avoid lost updates?** Distinct UUIDs each win their own insert. PostgreSQL serializes conflicting increments to the same link/day row. A repeated UUID does not reach the increment.
5. **How does a session survive load balancing?** Nginx distributes requests, and each Spring Session filter uses the same Redis namespace. No sticky routing is required. Rechecking enabled status prevents a disabled user from continuing with an old session.
6. **Why a Lua script?** Redis runs expiry, count and admission atomically. Separate commands could interleave and exceed the limit. During an outage each replica falls back to an independent local window, increasing the possible cluster-wide allowance.
7. **Why a daily table?** It preserves totals past raw event retention and bounds report reads by days. It adds a possible hot row and a consistency invariant.
8. **How would you scale further?** Check pool waits, query plans, outbox age and consumer lag. Add read replicas for lag-tolerant reports. Stale replicas are unsafe for revocation checks. More web replicas can increase pressure on shared storage.
9. **How do you optimize a page?** Measure the network waterfall and long tasks. Server rendering, small compressed assets and reserved dimensions reduce main-thread work and layout shifts. Lighthouse measures a lab navigation. Real-user INP requires field data.

## Three résumé bullets

- Built Trim in Java 21 and Spring Boot with PostgreSQL, owner-only private links and transactional collision handling. Verified that exactly one of eight concurrent requests could claim the same alias.
- Implemented a PostgreSQL outbox and idempotent Kafka consumer. Verified that 80 deliveries of 40 unique events counted once per event and that queued clicks recovered after a broker restart.
- Tested three Nginx-balanced replicas with shared Redis sessions and rate limits. Measured 749 successful hot-link redirects across the replicas with a 99.60% URL cache hit ratio in an eight-user k6 run.
