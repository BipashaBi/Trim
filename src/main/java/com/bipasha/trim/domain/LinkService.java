package com.bipasha.trim.domain;

import static com.bipasha.trim.domain.Failure.*;

import com.bipasha.trim.cache.MappingCache;
import com.bipasha.trim.domain.Account.Viewer;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LinkService {
  public record Create(String originalUrl, String alias, Boolean isPrivate, Instant expiresAt) {}

  public record Patch(
      String originalUrl,
      Boolean isPrivate,
      Boolean active,
      Instant expiresAt,
      Boolean clearExpiry) {}

  public record Redirect(long id, String target) {}

  private final Links links;
  private final ShortCodeGenerator generator;
  private final Destination destination;
  private final MappingCache cache;
  private final Directory directory;
  private final TransactionTemplate tx;

  @Value("${trim.guest-days}")
  public int guestDays;

  public LinkService(
      Links links,
      ShortCodeGenerator generator,
      Destination destination,
      MappingCache cache,
      Directory directory,
      PlatformTransactionManager manager) {
    this.links = links;
    this.generator = generator;
    this.destination = destination;
    this.cache = cache;
    this.directory = directory;
    tx = new TransactionTemplate(manager);
    tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  private Instant future(Instant expires) {
    if (expires != null
        && (!expires.isAfter(Instant.now())
            || expires.isAfter(Instant.parse("9999-12-31T23:59:59Z"))))
      throw invalid("Choose a future expiration date.");
    return expires;
  }

  public Link.View create(Viewer owner, Create input) {
    String original = destination.validate(input.originalUrl);
    boolean custom = input.alias != null && !input.alias.isBlank();
    boolean privacy = Boolean.TRUE.equals(input.isPrivate);
    if (owner == null && (privacy || custom || input.expiresAt != null))
      throw new Failure(403, "Sign in to customize links.");
    if (custom && !ShortCodeGenerator.valid(input.alias))
      throw invalid("Use 3–32 letters, numbers, dashes or underscores and avoid reserved names.");
    Instant expiry =
        owner == null ? Instant.now().plus(Duration.ofDays(guestDays)) : future(input.expiresAt);
    Long uid = owner == null ? null : owner.id();
    for (int i = 0; i < 6; i++) {
      String code = custom ? input.alias : generator.next();
      if (!ShortCodeGenerator.valid(code)) continue;
      try {
        return tx.execute(
            status -> {
              Link l = links.saveAndFlush(new Link(original, code, uid, privacy, expiry));
              directory.audit(uid, "CREATE", "link", l.id);
              return l.view(destination.origin, 0);
            });
      } catch (DataIntegrityViolationException ex) {
        if (!(ex.getMostSpecificCause() instanceof java.sql.SQLException sql)
            || !"23505".equals(sql.getSQLState())) throw ex;
        if (custom) throw new Failure(409, "That alias is already in use.");
      }
    }
    throw new Failure(503, "Could not allocate a short code. Try again.");
  }

  Link owned(Viewer user, long id) {
    return links
        .findById(id)
        .filter(
            l ->
                user != null
                    && user.enabled()
                    && Long.valueOf(user.id()).equals(l.ownerId)
                    && l.deletedAt == null)
        .orElseThrow(Failure::missing);
  }

  public void change(Viewer user, long id, Patch patch, boolean delete) {
    String code =
        tx.execute(
            status -> {
              Link l = owned(user, id);
              if (delete) l.deletedAt = Instant.now();
              else {
                if (patch.originalUrl != null)
                  l.originalUrl = destination.validate(patch.originalUrl);
                if (patch.active != null) l.isActive = patch.active;
                if (patch.isPrivate != null) l.isPrivate = patch.isPrivate;
                if (Boolean.TRUE.equals(patch.clearExpiry)) l.expiresAt = null;
                else if (patch.expiresAt != null) l.expiresAt = future(patch.expiresAt);
              }
              l.updatedAt = Instant.now();
              directory.audit(user.id(), delete ? "DELETE" : "UPDATE", "link", id);
              return l.shortCode;
            });
    cache.evict(code);
  }

  public void moderate(Viewer admin, long id, boolean active) {
    Directory.requireAdmin(admin);
    String code =
        tx.execute(
            status -> {
              Link l =
                  links.findById(id).filter(v -> v.deletedAt == null).orElseThrow(Failure::missing);
              l.blocked = !active;
              l.updatedAt = Instant.now();
              directory.audit(admin.id(), active ? "UNBLOCK" : "BLOCK", "link", id);
              return l.shortCode;
            });
    cache.evict(code);
  }

  public Redirect resolve(String code, Viewer viewer) {
    if (!ShortCodeGenerator.valid(code)) throw missing();
    var guard = links.guard(code).orElseThrow(Failure::missing);
    guard.check(viewer);
    String target =
        cache.get(
            code,
            guard,
            () -> links.target(guard.id(), guard.version()).orElseThrow(Failure::missing));
    guard.check(viewer);
    return new Redirect(guard.id(), target);
  }
}
