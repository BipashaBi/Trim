package com.bipasha.trim.security;

import com.bipasha.trim.domain.*;
import com.bipasha.trim.domain.Account.Viewer;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.slf4j.MDC;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.*;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
public class Security {
  private final HttpSessionSecurityContextRepository repository =
      new HttpSessionSecurityContextRepository();
  private final HttpSessionCsrfTokenRepository csrf = new HttpSessionCsrfTokenRepository();

  @Bean
  PasswordEncoder encoder() {
    return new BCryptPasswordEncoder(12);
  }

  @Bean
  org.springframework.security.core.userdetails.UserDetailsService noBasicAuth() {
    return name -> {
      throw new org.springframework.security.core.userdetails.UsernameNotFoundException(
          "Use Trim sign in");
    };
  }

  public void signIn(Viewer user, HttpServletRequest req, HttpServletResponse res) {
    if (req.getSession(false) != null) req.changeSessionId();
    csrf.saveToken(null, req, res);
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
        UsernamePasswordAuthenticationToken.authenticated(
            user.email(), null, List.of(new SimpleGrantedAuthority("ROLE_" + user.role()))));
    SecurityContextHolder.setContext(context);
    repository.saveContext(context, req, res);
  }

  public void signOut(HttpServletRequest req) {
    SecurityContextHolder.clearContext();
    if (req.getSession(false) != null) req.getSession().invalidate();
  }

  private void reject(HttpServletRequest req, HttpServletResponse res, int status)
      throws IOException {
    if (req.getRequestURI().startsWith("/api/")) {
      res.setStatus(status);
      res.setContentType("application/problem+json");
      res.getWriter()
          .print(
              "{\"status\":"
                  + status
                  + ",\"title\":\""
                  + (status == 401 ? "Sign in required" : "Access denied")
                  + "\"}");
    } else if (status == 401) res.sendRedirect("/login");
    else res.sendError(status);
  }

  @Bean
  SecurityFilterChain filter(HttpSecurity http, Directory directory) throws Exception {
    http.securityContext(c -> c.securityContextRepository(repository))
        .csrf(c -> c.csrfTokenRepository(csrf))
        .logout(c -> c.disable())
        .requestCache(c -> c.disable())
        .authorizeHttpRequests(
            a ->
                a.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers(
                        "/",
                        "/login",
                        "/register",
                        "/shorten",
                        "/s/**",
                        "/error",
                        "/robots.txt",
                        "/trim-share.png",
                        "/sitemap.xml",
                        "/*.svg",
                        "/*.js",
                        "/*.css",
                        "/api/v1/auth/**",
                        "/actuator/health",
                        "/actuator/health/**")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/urls")
                    .permitAll()
                    .requestMatchers(
                        "/admin/**",
                        "/api/v1/admin/**",
                        "/actuator/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/v3/api-docs/**")
                    .hasRole("ADMIN")
                    .anyRequest()
                    .authenticated())
        .exceptionHandling(
            c ->
                c.authenticationEntryPoint((r, s, e) -> reject(r, s, 401))
                    .accessDeniedHandler((r, s, e) -> reject(r, s, 403)))
        .addFilterAfter(
            new OncePerRequestFilter() {
              protected void doFilterInternal(
                  HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                  throws IOException, ServletException {
                String path = req.getRequestURI();
                String id = UUID.randomUUID().toString();
                res.setHeader("X-Request-ID", id);
                if (!path.equals("/")
                    && !path.equals("/trim-share.png")
                    && !path.equals("/robots.txt")
                    && !path.equals("/sitemap.xml")
                    && !path.matches("/mark(-[a-f0-9]+)?[.]svg")) {
                  res.setHeader("X-Robots-Tag", "noindex, nofollow");
                }
                String style = path.startsWith("/swagger-ui/") ? " 'unsafe-inline'" : "";
                res.setHeader(
                    "Content-Security-Policy",
                    "default-src 'self'; style-src 'self'"
                        + style
                        + "; img-src 'self' data:; object-src 'none'; base-uri 'none';"
                        + " frame-ancestors 'none'; form-action 'self'");
                res.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
                res.setHeader("Referrer-Policy", "no-referrer");
                try (var ignored = MDC.putCloseable("requestId", id)) {
                  var auth = SecurityContextHolder.getContext().getAuthentication();
                  if (auth != null) {
                    Viewer user = directory.lookup(auth.getName());
                    if (user == null
                        || !auth.getAuthorities()
                            .contains(new SimpleGrantedAuthority("ROLE_" + user.role())))
                      signOut(req);
                    else req.setAttribute("viewer", user);
                  }
                  chain.doFilter(req, res);
                }
              }
            },
            SecurityContextHolderFilter.class);
    return http.build();
  }
}
