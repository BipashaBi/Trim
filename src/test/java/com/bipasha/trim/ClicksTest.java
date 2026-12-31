package com.bipasha.trim.analytics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ClicksTest {
  @Test
  void minimize() {
    var event = Clicks.event(1, "https://example.org/private?key=x", "Firefox/21 Mobile");
    assertEquals("example.org", event.referrer());
    assertEquals("Firefox", event.browser());
    assertEquals("Mobile", event.device());
    assertNull(Clicks.domain("http://192.0.2.1/"));
    assertNull(Clicks.domain("bad url"));
    assertEquals("Unknown", Clicks.event(1, null, null).device());
  }
}
