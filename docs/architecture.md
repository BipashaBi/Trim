# Trim architecture and operations

## Creating links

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

## Resolving links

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

Failed checks exit before event creation. HEAD requests can resolve without counting a click. QR generation validates access and encodes the short link locally. Development replaces the Redis limiter with a synchronized sliding window and writes the click and aggregate synchronously.

## Failure model

Each publisher claims up to 100 rows in a pass. Waiting for Kafka under a database lock holds a connection. A send failure rolls the batch back and the next attempt may duplicate previously acknowledged messages. The consumer retries recoverable failures three times with fixed backoff before sending to `url-click-events.DLT`. Inspect and repair dead letters before manual replay. Preserve the UUID. Events over 90 days old are ignored even on replay. Kafka retains seven days of data by default here, so a consumer outage beyond retention risks loss. A single broker, Redis node and PostgreSQL instance remain failure points.

Redis uses `url:public:`, `trim:session:`, `rate:` and `temp:` namespaces. No private mapping is populated. TTL is the smaller of remaining lifetime and configured duration. Eviction follows commit. An outage can leave old public versions resident until TTL expiry. The database guard rejects stale entries. Session-dependent routes need working Redis. Public redirects degrade to anonymous access if session storage is unavailable. Mid-request network failures can still interrupt a response.

## Operational checks

Liveness checks process health. Readiness checks acceptance and PostgreSQL. Redis and Kafka health are visible in full health to administrators. Excluding them from readiness lets fallback paths operate. Look for Micrometer `http.server.requests` by URI and status for creation latency and errors, `trim.redirect`, `trim.cache` tagged by result, `trim.rate.limited`, `trim.rate.fallback` and Kafka failure counters. Counters appear on first observation. Use X-Request-ID to correlate logs. Monitor pending outbox ages and Kafka consumer lag.
