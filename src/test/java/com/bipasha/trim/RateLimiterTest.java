package com.bipasha.trim.ratelimit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class RateLimiterTest {
  @Test
  void slidingBoundary() {
    var limiter = new RateLimiter(mock(ObjectProvider.class), new SimpleMeterRegistry());
    for (int i = 0; i < 10; i++) assertEquals(0, limiter.local("guest", 10, i));
    assertEquals(60, limiter.local("guest", 10, 10));
    assertEquals(1, limiter.local("guest", 10, 59999));
    assertEquals(0, limiter.local("guest", 10, 60000));
    assertEquals(0, limiter.local("other", 10, 60000));
  }
}
