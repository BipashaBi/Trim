# Trim design review

## Invariants

| Invariant | Enforced by | Remaining failure mode |
| --- | --- | --- |
| A name maps to at most one link | Case-sensitive PostgreSQL unique index, retained tombstones | A popular alias may remain unavailable after deletion |
| Only the owner may resolve a private link | Account verification and per-request guard | A redirect authorized before an edit may complete afterwards |
| A paused or blocked link cannot redirect | Separate owner and moderator flags in the guard | Stale reads would be dangerous on an asynchronous replica |
| A redirect is issued after recording | Synchronous transaction in development, outbox commit in distributed mode | A client can disconnect between commit and receipt of the 302 |
| One UUID contributes at most once | Primary key, atomic insert and upsert in one transaction | Messages older than 90 days are intentionally ignored |
| A session follows the user | Shared Redis namespace and identical security configuration | Redis failure disrupts authenticated routes |

## Capacity questions

A seven-character code fits in a small unique index. Shortening many times does not need a central ID service because PostgreSQL arbitrates the occasional conflicting draw. A sequence encoded in Base62 can be appropriate when predictability and central coordination are acceptable. A Snowflake-style scheme trades the database sequence for worker allocation, time ordering and rollback handling. Both alternatives still need a plan for overlap with custom aliases.

Estimate raw storage by multiplying successful redirects per second by 86,400 and by the retention window. Measure bytes per event on a representative dataset with `pg_total_relation_size('click_events')`, including indexes. Leave headroom for write-ahead logs, backups and temporary outbox accumulation. For an outage, outstanding event count grows approximately as incoming redirect rate times downtime. Recovery needs consumer throughput above the live incoming rate.

A hot public link is an adverse case for the daily counter. More partitions parallelize event decoding but do not remove row locking within PostgreSQL. Consider partial sums by worker or bucket, batched increments, and reconciliation against the event stream. Validate any change by replaying duplicates and comparing totals. At four JVMs and a pool maximum of twelve, allow up to 48 database connections plus migration, maintenance and administration headroom.

## What to investigate next

1. Profile latency by component using the same CPU budget, request sequence and warm-up. Repeat cache-on and cache-off on the same topology. The small local comparison cannot isolate all variables.
2. Alert on old outbox rows, dead letters, session failures and rising Redis fallback counts. Add broker replication and standby databases before describing the service as highly available.
3. Replace high-offset paging with keyset cursors and evaluate a trigram search index against representative owner data. Add chunked retention deletion and explicit destination erasure.
4. Test account recovery and abuse reporting as separate product features. Scope tenant-specific policies before introducing team sharing.
