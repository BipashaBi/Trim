package com.bipasha.trim.ratelimit;

import com.bipasha.trim.domain.Account.Viewer;
import com.bipasha.trim.domain.Failure;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class RateLimiter {
  private static final DefaultRedisScript<Long> WINDOW =
      new DefaultRedisScript<>(
          """
          local t=redis.call('TIME')
          local now=t[1]*1000+math.floor(t[2]/1000)
          redis.call('ZREMRANGEBYSCORE',KEYS[1],'-inf',now-60000)
          if redis.call('ZCARD',KEYS[1])>=tonumber(ARGV[1]) then
            local first=redis.call('ZRANGE',KEYS[1],0,0,'WITHSCORES')
            return math.ceil((first[2]+60000-now)/1000)
          end
          redis.call('ZADD',KEYS[1],now,ARGV[2])
          redis.call('EXPIRE',KEYS[1],60)
          return 0
          """,
          Long.class);
  private final Map<String, Deque<Long>> windows = new HashMap<>();
  private final StringRedisTemplate redis;
  private final MeterRegistry metrics;

  @Value("${trim.guest-limit}")
  int guestLimit;

  @Value("${trim.user-limit}")
  int userLimit;

  @Value("${trim.redirect-limit}")
  int redirectLimit;

  @Value("${spring.datasource.password}")
  String secret;

  public RateLimiter(ObjectProvider<StringRedisTemplate> redis, MeterRegistry metrics) {
    this.redis = redis.getIfAvailable();
    this.metrics = metrics;
  }

  private String identity(HttpServletRequest request) {
    String ip =
        redis != null && request.getHeader("X-Real-IP") != null
            ? request.getHeader("X-Real-IP")
            : request.getRemoteAddr();
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(ip.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.GeneralSecurityException ex) {
      throw new IllegalStateException(ex);
    }
  }

  public void check(String action, Viewer user, HttpServletRequest req) {
    String key = "rate:" + action + ":" + (user == null ? identity(req) : "user:" + user.id());
    int limit =
        switch (action) {
          case "redirect" -> redirectLimit;
          case "auth" -> 30;
          default -> user == null ? guestLimit : userLimit;
        };
    long retry;
    try {
      retry =
          redis == null
              ? local(key, limit, System.currentTimeMillis())
              : redis.execute(
                  WINDOW, List.of(key), String.valueOf(limit), UUID.randomUUID().toString());
    } catch (DataAccessException ex) {
      metrics.counter("trim.rate.fallback").increment();
      retry = local(key, limit, System.currentTimeMillis());
    }
    if (retry > 0) {
      metrics.counter("trim.rate.limited", "action", action).increment();
      throw new Failure(429, "Too many requests. Try again in " + retry + " seconds.", (int) retry);
    }
  }

  synchronized long local(String key, int limit, long now) {
    Deque<Long> q = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
    while (!q.isEmpty() && q.getFirst() <= now - 60000) q.removeFirst();
    if (q.size() >= limit) return Math.max(1, (q.getFirst() + 60999 - now) / 1000);
    q.add(now);
    return 0;
  }

  @Scheduled(fixedDelay = 60000)
  synchronized void prune() {
    long cutoff = System.currentTimeMillis() - 60000;
    windows.values().removeIf(q -> q.isEmpty() || q.getLast() <= cutoff);
  }
}
