package com.bipasha.trim.cache;

import com.bipasha.trim.domain.Links.Guard;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.*;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class MappingCache {
  private final StringRedisTemplate redis;
  private final MeterRegistry metrics;
  private final long seconds;
  private final Object[] locks = Stream.generate(Object::new).limit(256).toArray();

  public MappingCache(
      ObjectProvider<StringRedisTemplate> redis,
      MeterRegistry metrics,
      @Value("${trim.cache-seconds}") long seconds) {
    this.redis = redis.getIfAvailable();
    this.metrics = metrics;
    this.seconds = seconds;
  }

  private String key(String code) {
    return "url:public:" + code;
  }

  public void evict(String code) {
    if (redis != null)
      try {
        redis.delete(key(code));
      } catch (DataAccessException e) {
        count("error");
      }
  }

  private void count(String result) {
    metrics.counter("trim.cache", "result", result).increment();
  }

  public String get(String code, Guard guard, Supplier<String> load) {
    if (guard.privacy() || redis == null || seconds <= 0) return load.get();
    String prefix = guard.version() + "\n";
    synchronized (locks[code.hashCode() & 255]) {
      try {
        String value = redis.opsForValue().get(key(code));
        if (value != null && value.startsWith(prefix)) {
          count("hit");
          return value.substring(prefix.length());
        }
      } catch (DataAccessException ex) {
        count("error");
        return load.get();
      }
      count("miss");
      String url = load.get();
      Duration ttl = Duration.ofSeconds(seconds);
      if (guard.expiry() != null) {
        Duration remaining = Duration.between(Instant.now(), guard.expiry());
        if (remaining.compareTo(ttl) < 0) ttl = remaining;
      }
      if (ttl.toMillis() > 0)
        try {
          redis.opsForValue().set(key(code), prefix + url, ttl);
        } catch (DataAccessException ex) {
          count("error");
        }
      return url;
    }
  }
}
