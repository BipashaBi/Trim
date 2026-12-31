package com.bipasha.trim;

import static org.junit.jupiter.api.Assertions.*;

import com.bipasha.trim.config.ProductionOrigin;
import com.bipasha.trim.domain.*;
import java.time.Instant;
import java.util.stream.IntStream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DomainTest {
  @Test
  void productionRejectsPlainHttp() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new ProductionOrigin(new Destination("http://trim.example")));
    assertDoesNotThrow(() -> new ProductionOrigin(new Destination("https://trim.example")));
  }

  @Test
  void codes() {
    var generator = new ShortCodeGenerator(7);
    IntStream.range(0, 1000).forEach(i -> assertTrue(generator.next().matches("[a-zA-Z0-9]{7}")));
    assertThrows(IllegalArgumentException.class, () -> new ShortCodeGenerator(2));
    assertTrue(ShortCodeGenerator.valid("My_link-1"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "ab",
        "a/b",
        "AdMiN",
        "api",
        "login",
        "a b",
        "tooLong123456789012345678901234567890"
      })
  void reserved(String alias) {
    assertFalse(ShortCodeGenerator.valid(alias));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "ftp://site.org",
        "javascript:alert(1)",
        "//a.com",
        "http:/bad",
        "https://user:pass@site.org",
        "https://site.org:99999",
        "https://a.com/%0a",
        "http://TRIM.example./s/abc",
        "https://trim.example:443/s/abc"
      })
  void reject(String input) {
    assertThrows(Failure.class, () -> new Destination("https://trim.example").validate(input));
  }

  @Test
  void privateAndExpired() {
    var guard = new Links.Guard(10, 1L, true, true, Instant.EPOCH, 0);
    assertEquals(404, assertThrows(Failure.class, () -> guard.check(null)).status);
    var owner = new Account.Viewer(1, "Owner", "a@b", "USER", true, Instant.now());
    assertEquals(410, assertThrows(Failure.class, () -> guard.check(owner)).status);
    assertThrows(Failure.class, () -> Directory.requireAdmin(owner));
  }
}
