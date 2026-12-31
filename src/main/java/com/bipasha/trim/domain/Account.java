package com.bipasha.trim.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "users")
public class Account {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  Long id;

  String name, email, passwordHash, role;
  boolean enabled = true;
  Instant createdAt = Instant.now(), updatedAt = createdAt;

  protected Account() {}

  Account(String name, String email, String hash, String role) {
    this.name = name;
    this.email = email;
    this.passwordHash = hash;
    this.role = role;
  }

  public record Viewer(
      long id, String name, String email, String role, boolean enabled, Instant createdAt) {
    public boolean admin() {
      return "ADMIN".equals(role);
    }
  }

  Viewer view() {
    return new Viewer(id, name, email, role, enabled, createdAt);
  }
}
