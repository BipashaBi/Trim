package com.bipasha.trim.domain;

import java.net.URI;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class Destination {
  public final String origin;
  private final String host;

  public Destination(@Value("${trim.public-base-url}") String base) {
    origin = base.replaceAll("/+$", "");
    URI uri = parse(origin);
    if (!uri.getRawPath().isEmpty() || uri.getRawQuery() != null || uri.getFragment() != null)
      throw new IllegalArgumentException("Configure an HTTP(S) origin");
    host = normalize(uri);
  }

  private String normalize(URI uri) {
    return uri.getHost().toLowerCase(Locale.ROOT).replaceAll("[.]+$", "");
  }

  private URI parse(String value) {
    if (value != null && value.length() <= 2048) {
      try {
        URI u = URI.create(value);
        if (("https".equalsIgnoreCase(u.getScheme()) || "http".equalsIgnoreCase(u.getScheme()))
            && u.getHost() != null
            && u.getUserInfo() == null
            && u.getPort() <= 65535
            && u.getPort() != 0
            && !u.getRawAuthority().endsWith(":")
            && !u.getRawAuthority().contains("%")
            && !value.matches("(?i).*%(0d|0a).*")) return u;
      } catch (IllegalArgumentException ignored) {
      }
    }
    throw Failure.invalid("Enter a valid HTTP or HTTPS URL without credentials.");
  }

  public String validate(String value) {
    URI u = parse(value);
    if (normalize(u).equals(host))
      throw Failure.invalid("Choose a destination outside this Trim domain.");
    String url = u.toASCIIString();
    if (url.length() > 2048) throw Failure.invalid("URL exceeds 2048 characters.");
    return url;
  }
}
