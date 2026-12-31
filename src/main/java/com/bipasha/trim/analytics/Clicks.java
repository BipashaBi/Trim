package com.bipasha.trim.analytics;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.*;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Clicks {
  public record Event(
      UUID eventId, long linkId, Instant at, String referrer, String browser, String device) {}

  private final JdbcTemplate db;
  private final ObjectMapper json;
  private final boolean distributed;

  public Clicks(JdbcTemplate db, ObjectMapper json, Environment env) {
    this.db = db;
    this.json = json;
    distributed = env.matchesProfiles("distributed");
  }

  static String domain(String referer) {
    if (referer == null) return null;
    try {
      URI uri = URI.create(referer);
      String host = uri.getHost();
      if (host != null
          && host.length() <= 253
          && !host.matches("[0-9.]+")
          && !host.contains(":")
          && ("https".equalsIgnoreCase(uri.getScheme())
              || "http".equalsIgnoreCase(uri.getScheme()))) return host.toLowerCase(Locale.ROOT);
    } catch (IllegalArgumentException ignored) {
    }
    return null;
  }

  static Event event(long id, String referer, String ua) {
    String agent = ua == null ? "" : ua.toLowerCase(Locale.ROOT);
    String browser =
        agent.contains("edg/")
            ? "Edge"
            : agent.contains("firefox/")
                ? "Firefox"
                : agent.contains("chrome/")
                    ? "Chrome"
                    : agent.contains("safari/") ? "Safari" : "Unknown";
    String device =
        agent.contains("ipad") || agent.contains("tablet")
            ? "Tablet"
            : agent.contains("mobile") || agent.contains("iphone")
                ? "Mobile"
                : agent.contains("windows nt")
                        || agent.contains("macintosh")
                        || agent.contains("x11")
                    ? "Desktop"
                    : "Unknown";
    return new Event(UUID.randomUUID(), id, Instant.now(), domain(referer), browser, device);
  }

  @Transactional
  public void record(long linkId, HttpServletRequest request) {
    Event event = event(linkId, request.getHeader("Referer"), request.getHeader("User-Agent"));
    if (!distributed) {
      consume(event);
      return;
    }
    try {
      db.update(
          "insert into outbox_events(event_id,payload) values(?,?)",
          event.eventId,
          json.writeValueAsString(event));
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException(ex);
    }
  }

  @Transactional
  public void consume(Event e) {
    if (e.at.isBefore(Instant.now().minus(Duration.ofDays(90)))) return;
    int inserted =
        db.update(
            """
insert into click_events(event_id,short_url_id,clicked_at,referrer_domain,browser_family,device_type)
values(?,?,?,?,?,?) on conflict(event_id) do nothing
""",
            e.eventId,
            e.linkId,
            e.at.atOffset(ZoneOffset.UTC),
            e.referrer,
            e.browser,
            e.device);
    if (inserted == 1)
      db.update(
          """
insert into daily_url_statistics(short_url_id,event_date,click_count) values(?,?,1)
on conflict(short_url_id,event_date) do update set click_count=daily_url_statistics.click_count+1
""",
          e.linkId,
          e.at.atZone(ZoneOffset.UTC).toLocalDate());
  }

  @Scheduled(cron = "0 7 3 * * *", zone = "UTC")
  public void prune() {
    db.update("delete from click_events where clicked_at < now()-interval '90 days'");
    db.update("delete from audit_logs where created_at < now()-interval '365 days'");
  }
}
