package com.bipasha.trim.domain;

import static com.bipasha.trim.domain.Failure.*;

import com.bipasha.trim.domain.Account.Viewer;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class Reports {
  public record Page<T>(List<T> items, long total, int page, int size) {
    public long pages() {
      return (total + size - 1) / size;
    }

    public long getTotalPages() {
      return pages();
    }
  }

  public record Query(String q, String filter, String sort, int page, int size) {
    public Query {
      q = q == null ? "" : q.strip();
      filter = filter == null ? "" : filter;
      sort = sort == null ? "" : sort;
      if (q.length() > 100 || size < 1 || size > 100 || page < 0 || page > 1000000)
        throw invalid("Invalid page or query.");
    }
  }

  public record Point(LocalDate day, long clicks) {}

  public record Slice(String label, long clicks) {}

  public record Stats(
      long links,
      long active,
      long expired,
      long clicks,
      long today,
      long week,
      long month,
      List<Point> daily,
      List<Slice> devices,
      List<Slice> browsers,
      List<Slice> referrers,
      List<Slice> top) {}

  private final JdbcTemplate db;
  private final Destination base;
  private final LinkService service;

  public Reports(JdbcTemplate db, Destination base, LinkService service) {
    this.db = db;
    this.base = base;
    this.service = service;
  }

  private static final String COUNT =
      "coalesce((select sum(click_count) from daily_url_statistics d where d.short_url_id=l.id),0)";
  private static final String ACTIVE =
      "is_active and not blocked and (expires_at is null or expires_at>now())";

  private static Instant instant(java.sql.ResultSet rs, String column)
      throws java.sql.SQLException {
    var ts = rs.getTimestamp(column);
    return ts == null ? null : ts.toInstant();
  }

  public Link.View one(Viewer actor, long id) {
    Link l = service.owned(actor, id);
    return l.view(
        base.origin,
        db.queryForObject(
            "select coalesce(sum(click_count),0) from daily_url_statistics where short_url_id=?",
            Long.class,
            id));
  }

  private <T> Page<T> page(
      Query q, String cols, String from, List<Object> params, String order, RowMapper<T> mapper) {
    long total = db.queryForObject("select count(*) " + from, Long.class, params.toArray());
    params.add(q.size);
    params.add(q.size * q.page);
    return new Page<>(
        db.query(
            "select " + cols + " " + from + " order by " + order + " limit ? offset ?",
            mapper,
            params.toArray()),
        total,
        q.page,
        q.size);
  }

  public Page<Link.View> links(Viewer actor, Query q, boolean admin) {
    if (admin) Directory.requireAdmin(actor);
    List<Object> params = new ArrayList<>();
    String from = "from short_urls l where deleted_at is null";
    if (!admin) {
      from += " and owner_id=?";
      params.add(actor.id());
    }
    if (!q.q.isBlank()) {
      from +=
          " and (strpos(lower(short_code),lower(?))>0 or "
              + (admin ? "not is_private and " : "")
              + "strpos(lower(original_url),lower(?))>0)";
      params.add(q.q);
      params.add(q.q);
    }
    from +=
        switch (q.filter) {
          case "active" -> " and " + ACTIVE;
          case "private" -> " and is_private";
          case "public" -> " and not is_private";
          case "expired" -> " and expires_at<=now()";
          case "disabled" -> " and (not is_active or blocked)";
          case "blocked" -> " and blocked";
          default -> "";
        };
    String order =
        switch (q.sort) {
          case "clicks" -> "clicks desc,id desc";
          case "oldest" -> "id";
          default -> "created_at desc,id desc";
        };
    String cols =
        "id,short_code,owner_id,is_private,is_active,blocked,expires_at,created_at,"
            + (admin
                ? "case when is_private then null else original_url end as original_url,case when"
                      + " is_private then 0 else "
                    + COUNT
                    + " end"
                : "original_url," + COUNT)
            + " as clicks";
    return page(
        q,
        cols,
        from,
        params,
        order,
        (rs, n) ->
            new Link.View(
                rs.getLong(1),
                rs.getString("original_url"),
                rs.getString(2),
                base.origin + "/s/" + rs.getString(2),
                rs.getObject(3, Long.class),
                rs.getBoolean(4),
                rs.getBoolean(5),
                rs.getBoolean(6),
                instant(rs, "expires_at"),
                instant(rs, "created_at"),
                rs.getLong("clicks")));
  }

  public Page<Viewer> users(Viewer admin, Query q) {
    Directory.requireAdmin(admin);
    String from = "from users where strpos(lower(name||' '||email),lower(?))>0";
    if (q.filter.equals("disabled")) from += " and not enabled";
    if (q.filter.equals("active")) from += " and enabled";
    return page(
        q,
        "id,name,email,role,enabled,created_at",
        from,
        new ArrayList<>(List.of(q.q)),
        "id desc",
        (rs, n) ->
            new Viewer(
                rs.getLong(1),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getBoolean(5),
                instant(rs, "created_at")));
  }

  public record Audit(Long actor, String action, String resource, long id, Instant time) {}

  public Page<Audit> logs(Viewer admin, Query q) {
    Directory.requireAdmin(admin);
    return page(
        q,
        "actor_id,action,resource_type,resource_id,created_at",
        "from audit_logs where strpos(lower(action||' '||resource_type),lower(?))>0",
        new ArrayList<>(List.of(q.q)),
        "created_at desc,id desc",
        (rs, n) ->
            new Audit(
                rs.getObject(1, Long.class),
                rs.getString(2),
                rs.getString(3),
                rs.getLong(4),
                instant(rs, "created_at")));
  }

  private List<Slice> slices(String field, String where, Object[] args) {
    return db.query(
        "select coalesce("
            + field
            + ",'Direct or unknown'),count(*) as hits "
            + where
            + " group by 1 order by hits desc,1 limit 10",
        (r, i) -> new Slice(r.getString(1), r.getLong(2)),
        args);
  }

  public Stats stats(Viewer user, Long id, int days, boolean platform) {
    if (days < 1 || days > 90) throw invalid("Choose 1 to 90 days.");
    if (platform) Directory.requireAdmin(user);
    if (id != null) service.owned(user, id);
    String where =
        " where l.deleted_at is null"
            + (platform ? "" : id != null ? " and l.id=?" : " and l.owner_id=?");
    Object[] args = platform ? new Object[0] : new Object[] {id != null ? id : user.id()};
    long[] counts =
        db.queryForObject(
            "select count(*),count(*) filter(where "
                + ACTIVE
                + "),count(*) filter(where expires_at<=now()) from short_urls l"
                + where,
            (r, n) -> new long[] {r.getLong(1), r.getLong(2), r.getLong(3)},
            args);
    String daily = " from daily_url_statistics d join short_urls l on l.id=d.short_url_id" + where;
    long[] totals =
        db.queryForObject(
            "select sum(click_count),sum(click_count) filter(where"
                + " event_date=current_date),sum(click_count) filter(where"
                + " event_date>=current_date-6),sum(click_count) filter(where"
                + " event_date>=current_date-29)"
                + daily,
            (r, n) -> new long[] {r.getLong(1), r.getLong(2), r.getLong(3), r.getLong(4)},
            args);
    Map<LocalDate, Long> values = new HashMap<>();
    db.query(
        "select event_date,sum(click_count)"
            + daily
            + " and event_date>=current_date-"
            + (days - 1)
            + " group by 1",
        (RowCallbackHandler) r -> values.put(r.getObject(1, LocalDate.class), r.getLong(2)),
        args);
    LocalDate today = LocalDate.now(ZoneOffset.UTC);
    var points =
        today
            .minusDays(days - 1)
            .datesUntil(today.plusDays(1))
            .map(date -> new Point(date, values.getOrDefault(date, 0L)))
            .toList();
    String events =
        "from click_events e join short_urls l on l.id=e.short_url_id"
            + where
            + " and clicked_at>=current_date-"
            + (days - 1);
    return new Stats(
        counts[0],
        counts[1],
        counts[2],
        totals[0],
        totals[1],
        totals[2],
        totals[3],
        points,
        platform ? List.of() : slices("device_type", events, args),
        platform ? List.of() : slices("browser_family", events, args),
        platform ? List.of() : slices("referrer_domain", events, args),
        platform ? List.of() : slices("short_code", events, args));
  }
}
