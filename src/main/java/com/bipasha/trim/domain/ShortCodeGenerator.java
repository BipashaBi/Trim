package com.bipasha.trim.domain;

import java.security.SecureRandom;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ShortCodeGenerator {
  private static final String ALPHABET =
      "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
  private static final Set<String> RESERVED =
      Set.of(
          "admin",
          "api",
          "login",
          "logout",
          "register",
          "settings",
          "dashboard",
          "analytics",
          "error",
          "actuator",
          "links",
          "create",
          "static",
          "shorten",
          "trim",
          "swagger",
          "robots",
          "sitemap");
  private final SecureRandom random = new SecureRandom();
  private final int length;

  public ShortCodeGenerator(@Value("${trim.code-length}") int length) {
    if (length < 3 || length > 32) throw new IllegalArgumentException("Invalid code length");
    this.length = length;
  }

  public static boolean valid(String code) {
    return code != null
        && code.matches("[a-zA-Z0-9_-]{3,32}")
        && !RESERVED.contains(code.toLowerCase(Locale.ROOT));
  }

  public String next() {
    StringBuilder code = new StringBuilder(length);
    for (int i = 0; i < length; i++) code.append(ALPHABET.charAt(random.nextInt(62)));
    return code.toString();
  }
}
