package com.bipasha.trim.domain;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface Links extends JpaRepository<Link, Long> {
  record Guard(long id, Long owner, boolean privacy, boolean active, Instant expiry, long version) {
    public void check(Account.Viewer user) {
      if (privacy && (user == null || !user.enabled() || !Long.valueOf(user.id()).equals(owner)))
        throw Failure.missing();
      if (!active) throw new Failure(410, "This link has been disabled.");
      if (expiry != null && !expiry.isAfter(Instant.now()))
        throw new Failure(410, "This link has expired.");
    }
  }

  @Query(
      "select new com.bipasha.trim.domain.Links$Guard(l.id,l.ownerId,l.isPrivate,(l.isActive and"
          + " not l.blocked),l.expiresAt,l.version) from Link l where l.shortCode=:code and"
          + " l.deletedAt is null")
  Optional<Guard> guard(String code);

  @Query("select l.originalUrl from Link l where l.id=:id and l.version=:version")
  Optional<String> target(long id, long version);
}
