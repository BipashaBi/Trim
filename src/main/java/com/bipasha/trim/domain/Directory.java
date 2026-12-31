package com.bipasha.trim.domain;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.bipasha.trim.domain.Account.Viewer;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Directory implements ApplicationRunner {
  public record Registration(
      @NotBlank @Size(max = 80) String name,
      @NotBlank @Email @Size(max = 254) String email,
      @NotNull @Size(min = 10, max = 72) String password) {}

  public record Login(
      @NotBlank @Size(max = 254) String email, @NotNull @Size(max = 72) String password) {}

  private final Accounts accounts;
  private final JdbcTemplate sql;
  private final PasswordEncoder encoder;
  private final String dummy;

  @Value("${trim.admin-email}")
  String adminEmail;

  @Value("${trim.admin-password}")
  String adminPassword;

  public Directory(Accounts accounts, JdbcTemplate sql, PasswordEncoder encoder) {
    this.accounts = accounts;
    this.sql = sql;
    this.encoder = encoder;
    dummy = encoder.encode(UUID.randomUUID().toString());
  }

  public Viewer lookup(String email) {
    return email == null
        ? null
        : accounts
            .findByEmail(email.toLowerCase(Locale.ROOT))
            .filter(a -> a.enabled)
            .map(Account::view)
            .orElse(null);
  }

  public Viewer authenticate(Login input) {
    Account a = accounts.findByEmail(input.email.toLowerCase(Locale.ROOT)).orElse(null);
    if (input.password.getBytes(UTF_8).length > 72
        || !encoder.matches(input.password, a == null ? dummy : a.passwordHash)
        || a == null
        || !a.enabled) throw new Failure(401, "Email or password is incorrect.");
    return a.view();
  }

  @Transactional
  public Viewer register(Registration input) {
    if (input.password.getBytes(UTF_8).length > 72)
      throw Failure.invalid("Password must fit in 72 bytes.");
    String email = input.email.toLowerCase(Locale.ROOT);
    if (email.equalsIgnoreCase(adminEmail)) throw new Failure(409, "Email is unavailable.");
    try {
      Account a =
          accounts.saveAndFlush(
              new Account(input.name.strip(), email, encoder.encode(input.password), "USER"));
      audit(a.id, "REGISTER", "user", a.id);
      return a.view();
    } catch (DataIntegrityViolationException ex) {
      throw new Failure(409, "Email is unavailable.");
    }
  }

  @Transactional
  public Viewer rename(Viewer actor, String name) {
    if (name == null || name.isBlank() || name.length() > 80)
      throw Failure.invalid("Enter a name up to 80 characters.");
    Account a = accounts.findById(actor.id()).orElseThrow(Failure::missing);
    a.name = name.strip();
    a.updatedAt = Instant.now();
    audit(actor.id(), "RENAME", "user", a.id);
    return a.view();
  }

  @Transactional
  public void enable(Viewer actor, long id, boolean enabled) {
    requireAdmin(actor);
    Account a = accounts.findById(id).orElseThrow(Failure::missing);
    if (a.role.equals("ADMIN")) throw new Failure(403, "Administrator accounts are protected.");
    a.enabled = enabled;
    a.updatedAt = Instant.now();
    audit(actor.id(), enabled ? "ENABLE" : "DISABLE", "user", id);
  }

  public static void requireAdmin(Viewer actor) {
    if (actor == null || !actor.admin() || !actor.enabled())
      throw new Failure(403, "Administrator access required.");
  }

  public void audit(Long actor, String action, String type, long id) {
    sql.update(
        "insert into audit_logs(actor_id,action,resource_type,resource_id) values(?,?,?,?)",
        actor,
        action,
        type,
        id);
  }

  public void run(ApplicationArguments args) {
    if (adminEmail.isBlank() && adminPassword.isEmpty()) return;
    if (!adminEmail.matches("[^@ ]+@[^@ ]+")
        || adminPassword.length() < 14
        || adminPassword.getBytes(UTF_8).length > 72)
      throw new IllegalStateException("Check Trim admin settings");
    sql.update(
        "insert into users(name,email,password_hash,role) values ('Administrator',?,?,'ADMIN') on"
            + " conflict(email) do nothing",
        adminEmail.toLowerCase(Locale.ROOT),
        encoder.encode(adminPassword));
  }
}
