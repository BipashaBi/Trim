# Trim database design

Flyway owns the PostgreSQL schema in `V1__trim.sql`. Hibernate validates the two mutable entities. Every application connection uses UTC. Email is canonicalized to lowercase and unique. Short codes use case-sensitive C collation, a unique B-tree and a syntax check. Soft deletion preserves both the unique reservation and the audit trail. A foreign key permits guest ownership to be null, with a check forbidding private guest records.

## Queries and contention

* A partial index on owner, descending creation time and id supports the usual My Links page. A second covers all live links for moderators. The expiry index helps range scans. The case-insensitive substring search can still scan a large owner set. Consider trigram indexes and keyset pagination after measuring actual query plans.
* `Reports` builds SQL from fixed sort/filter branches. Bound parameters carry all user input. A correlated aggregate over the unique link/date index supplies counts in the same SQL query. It avoids fetching a collection for each row. Each page has a separate count query. These queries use read committed isolation and can observe slightly different snapshots during concurrent writes.
* Every click UUID is the primary key. An insert that wins the race adds one to the unique link/day row using an atomic PostgreSQL upsert in the same transaction. Concurrent delivery of the same UUID has no second effect. Hot links can contend on one row. Shard daily counters if this dominates latency.
* Raw dimensions are indexed by link/time and removed after 90 days. Daily totals survive. An event older than 90 days is ignored on ingestion, including replay after cleanup. Audit rows expire after 365 days. The scheduled UTC cleanup runs at 03:07. The outbox is indexed by enqueue time and is removed on broker acknowledgement. Monitor queue age and disk space during outages.
* Reports exclude deleted links. Deleted rows and their destinations remain in PostgreSQL. Adopt a separate erasure or anonymization job before operating with regulated personal data. No geographic source is configured.

## Useful checks

```sql
SELECT version, success FROM flyway_schema_history;
SELECT count(*), min(created_at) AS oldest_pending FROM outbox_events;
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, is_private, is_active, version FROM short_urls
WHERE short_code = 'aB3x9K2' AND deleted_at IS NULL;
```
