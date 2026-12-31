package com.bipasha.trim;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

import com.bipasha.trim.analytics.*;
import com.bipasha.trim.domain.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.*;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
@SpringBootTest(
    properties = {
      "trim.admin-email=",
      "trim.admin-password=",
      "trim.public-base-url=https://trim.example",
      "trim.consumer=true"
    })
@ActiveProfiles("distributed")
class DistributedTest {
  @Container static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:17-alpine");

  @Container
  static GenericContainer<?> redis =
      new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

  @Container
  static org.testcontainers.kafka.KafkaContainer kafka =
      new org.testcontainers.kafka.KafkaContainer(
          DockerImageName.parse(System.getProperty("trim.test.kafka", "apache/kafka:3.9.1"))
              .asCompatibleSubstituteFor("apache/kafka"));

  @DynamicPropertySource
  static void configure(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", db::getJdbcUrl);
    r.add("spring.datasource.username", db::getUsername);
    r.add("spring.datasource.password", db::getPassword);
    r.add("spring.data.redis.host", redis::getHost);
    r.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    r.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
  }

  @Autowired LinkService links;
  @Autowired Directory users;
  @Autowired Reports reports;
  @Autowired StringRedisTemplate cache;
  @Autowired Clicks clicks;
  @Autowired JdbcTemplate sql;

  @Test
  void cacheAndDelivery() {
    var owner =
        users.register(
            new Directory.Registration(
                "Owner", "owner@example.test", UUID.randomUUID().toString()));
    var link =
        links.create(
            owner,
            new LinkService.Create(
                "https://example.org/test", "cache01", false, Instant.now().plusSeconds(60)));
    String key = "url:public:cache01";
    links.resolve("cache01", null);
    assertTrue(cache.hasKey(key));
    assertTrue(cache.getExpire(key) <= 60);
    String stale = cache.opsForValue().get(key);
    links.change(owner, link.id(), new LinkService.Patch(null, true, null, null, null), false);
    assertFalse(cache.hasKey(key));
    cache.opsForValue().set(key, stale);
    assertThrows(Failure.class, () -> links.resolve("cache01", null));
    links.change(
        owner,
        link.id(),
        new LinkService.Patch("https://example.org/new", false, null, null, null),
        false);
    cache.opsForValue().set(key, stale);
    assertEquals("https://example.org/new", links.resolve("cache01", null).target());
    sql.update("update short_urls set expires_at=now() where id=?", link.id());
    assertThrows(Failure.class, () -> links.resolve("cache01", null));
    clicks.record(link.id(), new MockHttpServletRequest());
    await()
        .atMost(Duration.ofSeconds(45))
        .untilAsserted(
            () -> {
              assertEquals(1, reports.stats(owner, link.id(), 7, false).clicks());
              assertEquals(
                  0, sql.queryForObject("select count(*) from outbox_events", Integer.class));
            });
  }
}
