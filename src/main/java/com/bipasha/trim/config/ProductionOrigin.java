package com.bipasha.trim.config;

import com.bipasha.trim.domain.Destination;
import java.net.URI;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public final class ProductionOrigin {
  public ProductionOrigin(Destination destination) {
    if (!"https".equalsIgnoreCase(URI.create(destination.origin).getScheme())) {
      throw new IllegalArgumentException("Trim production requires an HTTPS public origin");
    }
  }
}
