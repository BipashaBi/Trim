package com.bipasha.trim;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.bipasha.trim.analytics.Clicks;
import com.bipasha.trim.domain.*;
import com.bipasha.trim.domain.LinkService.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(properties = {"trim.admin-email=", "trim.admin-password="})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Testcontainers
class DatabaseTest {
  @Container
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

  @DynamicPropertySource
  static void configure(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", postgres::getJdbcUrl);
    r.add("spring.datasource.username", postgres::getUsername);
    r.add("spring.datasource.password", postgres::getPassword);
  }

  @Autowired LinkService service;
  @Autowired Directory users;
  @Autowired Reports reports;
  @Autowired Clicks clicks;
  @Autowired MockMvc mvc;
  @MockitoBean ShortCodeGenerator codes;

  private Account.Viewer account() {
    return users.register(
        new Directory.Registration(
            "Tester", UUID.randomUUID() + "@example.test", UUID.randomUUID().toString()));
  }

  private Create input(String alias) {
    return new Create("https://example.org/path", alias, false, null);
  }

  @Test
  void securityAndRedirect() throws Exception {
    when(codes.next()).thenReturn("guest01");
    String body = "{\"originalUrl\":\"https://example.org/path\"}";
    mvc.perform(post("/api/v1/urls").contentType("application/json").content(body))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/urls").with(csrf()).contentType("application/json").content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.shortCode").value("guest01"))
        .andExpect(jsonPath("$.expiresAt").isNotEmpty());
    mvc.perform(get("/s/guest01"))
        .andExpect(status().isFound())
        .andExpect(header().string("Location", "https://example.org/path"));
    mvc.perform(get("/api/v1/admin/users")).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/v1/urls").with(csrf()).contentType("application/json").content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400));
  }

  @Test
  void ownerAndPrivacy() {
    var owner = account();
    var other = account();
    var link = service.create(owner, input("owned01"));
    service.change(owner, link.id(), new Patch(null, true, null, null, null), false);
    assertThrows(Failure.class, () -> service.resolve("owned01", other));
    assertThrows(Failure.class, () -> reports.stats(other, link.id(), 7, false));
    assertThrows(Failure.class, () -> service.change(other, link.id(), null, true));
    assertEquals(link.originalUrl(), service.resolve("owned01", owner).target());
    service.change(owner, link.id(), new Patch(null, null, false, null, null), false);
    assertThrows(Failure.class, () -> service.resolve("owned01", owner));
    service.change(owner, link.id(), null, true);
    assertThrows(Failure.class, () -> reports.one(owner, link.id()));
  }

  @Test
  void concurrentAliasesAndGeneratedRetries() throws Exception {
    var owner = account();
    try (var pool = Executors.newFixedThreadPool(8)) {
      List<Callable<Integer>> calls =
          IntStream.range(0, 8)
              .mapToObj(
                  i ->
                      (Callable<Integer>)
                          () -> {
                            try {
                              service.create(owner, input("unique1"));
                              return 201;
                            } catch (Failure ex) {
                              return ex.status;
                            }
                          })
              .toList();
      var results = pool.invokeAll(calls);
      int wins = 0;
      for (var result : results) {
        if (result.get() == 201) wins++;
        else assertEquals(409, result.get());
      }
      assertEquals(1, wins);
      when(codes.next()).thenReturn("unique1", "unique1", "second1", "second2");
      var first = pool.submit(() -> service.create(null, input(null)));
      var second = pool.submit(() -> service.create(null, input(null)));
      assertNotEquals(first.get().id(), second.get().id());
      when(codes.next()).thenReturn("unique1");
      assertEquals(
          503, assertThrows(Failure.class, () -> service.create(null, input(null))).status);
    }
  }

  @Test
  void concurrentEventsAndWindows() throws Exception {
    var owner = account();
    long id = service.create(owner, input("click01")).id();
    Instant now = Instant.now();
    var events =
        IntStream.range(0, 40)
            .mapToObj(i -> new Clicks.Event(UUID.randomUUID(), id, now, null, "Firefox", "Desktop"))
            .toList();
    try (var pool = Executors.newFixedThreadPool(8)) {
      var jobs =
          IntStream.range(0, 80)
              .mapToObj(
                  i ->
                      (Callable<Void>)
                          () -> {
                            clicks.consume(events.get(i % 40));
                            return null;
                          })
              .toList();
      for (var result : pool.invokeAll(jobs)) result.get();
    }
    for (int d : List.of(5, 20, 40))
      clicks.consume(
          new Clicks.Event(
              UUID.randomUUID(), id, now.minus(Duration.ofDays(d)), null, "Firefox", "Desktop"));
    var stats = reports.stats(owner, id, 7, false);
    assertEquals(43, stats.clicks());
    assertEquals(40, stats.today());
    assertEquals(41, stats.week());
    assertEquals(42, stats.month());
    assertEquals(41, stats.daily().stream().mapToLong(Reports.Point::clicks).sum());
    assertEquals(41, stats.browsers().getFirst().clicks());
  }
}
