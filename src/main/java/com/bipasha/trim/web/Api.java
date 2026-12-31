package com.bipasha.trim.web;

import com.bipasha.trim.domain.*;
import com.bipasha.trim.domain.Account.Viewer;
import com.bipasha.trim.domain.LinkService.*;
import com.bipasha.trim.domain.Reports.*;
import com.bipasha.trim.ratelimit.RateLimiter;
import com.bipasha.trim.security.Security;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Api {
  private final Security security;
  private final Directory users;
  private final RateLimiter rate;
  private final LinkService service;
  private final Reports reports;

  public Api(
      Security security, Directory users, RateLimiter rate, LinkService service, Reports reports) {
    this.security = security;
    this.users = users;
    this.rate = rate;
    this.service = service;
    this.reports = reports;
  }

  @GetMapping("/auth/csrf")
  public Map<String, String> csrf(CsrfToken token) {
    return Map.of("token", token.getToken());
  }

  @PostMapping("/auth/register")
  @ResponseStatus(HttpStatus.CREATED)
  public Viewer register(@Valid @RequestBody Directory.Registration data, HttpServletRequest req) {
    rate.check("auth", null, req);
    return users.register(data);
  }

  @PostMapping("/auth/login")
  public Viewer login(
      @Valid @RequestBody Directory.Login data, HttpServletRequest req, HttpServletResponse res) {
    rate.check("auth", null, req);
    Viewer actor = users.authenticate(data);
    security.signIn(actor, req, res);
    return actor;
  }

  @PostMapping("/auth/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout(HttpServletRequest req) {
    security.signOut(req);
  }

  @PostMapping("/urls")
  @ResponseStatus(HttpStatus.CREATED)
  public Link.View create(
      @RequestAttribute(required = false) Viewer viewer,
      @RequestBody Create input,
      HttpServletRequest req) {
    rate.check("create", viewer, req);
    return service.create(viewer, input);
  }

  @GetMapping("/urls")
  public Page<Link.View> list(
      @RequestAttribute Viewer viewer,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String filter,
      @RequestParam(defaultValue = "newest") String sort,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return reports.links(viewer, new Query(q, filter, sort, page, size), false);
  }

  @GetMapping("/urls/{id}")
  public Link.View get(@RequestAttribute Viewer viewer, @PathVariable long id) {
    return reports.one(viewer, id);
  }

  @PatchMapping("/urls/{id}")
  public Link.View edit(
      @RequestAttribute Viewer viewer, @PathVariable long id, @RequestBody Patch input) {
    service.change(viewer, id, input, false);
    return reports.one(viewer, id);
  }

  @DeleteMapping("/urls/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@RequestAttribute Viewer viewer, @PathVariable long id) {
    service.change(viewer, id, null, true);
  }

  @GetMapping("/urls/{id}/analytics")
  public Stats analytics(
      @RequestAttribute Viewer viewer,
      @PathVariable long id,
      @RequestParam(defaultValue = "7") int days) {
    return reports.stats(viewer, id, days, false);
  }

  @GetMapping("/dashboard/statistics")
  public Stats dashboard(
      @RequestAttribute Viewer viewer, @RequestParam(defaultValue = "7") int days) {
    return reports.stats(viewer, null, days, false);
  }

  @GetMapping("/admin/urls")
  public Page<Link.View> moderate(
      @RequestAttribute Viewer viewer,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String filter,
      @RequestParam(defaultValue = "newest") String sort,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return reports.links(viewer, new Query(q, filter, sort, page, size), true);
  }

  @GetMapping("/admin/users")
  public Page<Viewer> accounts(
      @RequestAttribute Viewer viewer,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String filter,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return reports.users(viewer, new Query(q, filter, "", page, size));
  }

  public record Status(@NotNull Boolean active) {}

  @PatchMapping("/admin/urls/{id}/status")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void status(
      @RequestAttribute Viewer viewer, @PathVariable long id, @RequestBody @Valid Status data) {
    service.moderate(viewer, id, data.active);
  }

  @PatchMapping("/admin/users/{id}/status")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void accountStatus(
      @RequestAttribute Viewer viewer, @PathVariable long id, @RequestBody @Valid Status data) {
    users.enable(viewer, id, data.active);
  }
}
