package com.bipasha.trim.security;

import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.session.web.http.*;

@Configuration
@Profile("distributed")
public class SessionConfig {
  @Bean
  HttpSessionIdResolver sessionIds(
      StringRedisTemplate redis, @Value("${server.servlet.session.cookie.secure}") boolean secure) {
    var cookie = new DefaultCookieSerializer();
    cookie.setCookieName("TRIMSESSION");
    cookie.setUseSecureCookie(secure);
    cookie.setUseHttpOnlyCookie(true);
    cookie.setSameSite("Lax");
    var delegate = new CookieHttpSessionIdResolver();
    delegate.setCookieSerializer(cookie);
    return new HttpSessionIdResolver() {
      public List<String> resolveSessionIds(HttpServletRequest request) {
        var ids = delegate.resolveSessionIds(request);
        // With Redis offline a public redirect can still proceed anonymously.
        if (!ids.isEmpty() && request.getRequestURI().startsWith("/s/")) {
          try {
            redis.hasKey("temp:session-probe");
          } catch (DataAccessException unavailable) {
            return List.of();
          }
        }
        return ids;
      }

      public void setSessionId(
          HttpServletRequest request, HttpServletResponse response, String value) {
        delegate.setSessionId(request, response, value);
      }

      public void expireSession(HttpServletRequest request, HttpServletResponse response) {
        delegate.expireSession(request, response);
      }
    };
  }
}
