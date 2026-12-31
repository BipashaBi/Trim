package com.bipasha.trim.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "short_urls")
public class Link {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  Long id;

  String originalUrl, shortCode;
  Long ownerId;
  boolean isPrivate, blocked;
  boolean isActive = true;
  Instant expiresAt, deletedAt;
  Instant createdAt = Instant.now(), updatedAt = createdAt;
  @Version long version;

  protected Link() {}

  Link(String original, String code, Long owner, boolean privacy, Instant expiry) {
    originalUrl = original;
    shortCode = code;
    ownerId = owner;
    isPrivate = privacy;
    expiresAt = expiry;
  }

  public record View(
      long id,
      String originalUrl,
      String shortCode,
      String shortUrl,
      Long ownerId,
      boolean isPrivate,
      boolean active,
      boolean blocked,
      Instant expiresAt,
      Instant createdAt,
      long clicks) {
    public String status() {
      if (blocked) return "Blocked";
      if (!active) return "Disabled";
      return expired() ? "Expired" : "Active";
    }

    public boolean expired() {
      return expiresAt != null && !expiresAt.isAfter(Instant.now());
    }

    public String expiryLabel() {
      return expiresAt == null
          ? "No expiration"
          : "Expires " + expiresAt.toString().substring(0, 16).replace('T', ' ') + " UTC";
    }
  }

  View view(String origin, long clicks) {
    return new View(
        id,
        originalUrl,
        shortCode,
        origin + "/s/" + shortCode,
        ownerId,
        isPrivate,
        isActive,
        blocked,
        expiresAt,
        createdAt,
        clicks);
  }
}
