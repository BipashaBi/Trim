package com.bipasha.trim.config;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.*;

@Configuration
public class Documentation {
  @Bean
  OpenAPI specification() {
    return new OpenAPI()
        .info(
            new Info()
                .title("Trim API")
                .version("v1")
                .description(
                    "Send session cookies. Fetch /api/v1/auth/csrf and send its token as"
                        + " X-CSRF-TOKEN for every mutation. Refresh after login."));
  }

  @Bean
  GroupedOpenApi endpoints() {
    return GroupedOpenApi.builder().group("trim").pathsToMatch("/api/v1/**", "/s/**").build();
  }
}
