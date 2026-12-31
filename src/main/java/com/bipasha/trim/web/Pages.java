package com.bipasha.trim.web;

import com.bipasha.trim.domain.*;
import com.bipasha.trim.domain.Account.Viewer;
import com.bipasha.trim.domain.LinkService.*;
import com.bipasha.trim.domain.Reports.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import java.time.*;
import java.util.*;
import java.util.stream.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;

@Controller
public class Pages {
  private final Api api;
  private final LinkService service;
  private final Reports reports;
  private final Directory accounts;
  private final Destination destination;
  private final HealthEndpoint health;
  private final String verification;

  public Pages(
      Api api,
      LinkService service,
      Reports reports,
      Directory accounts,
      Destination destination,
      HealthEndpoint health,
      @Value("${trim.google-site-verification:}") String verification) {
    this.verification = verification.strip();
    this.api = api;
    this.service = service;
    this.reports = reports;
    this.accounts = accounts;
    this.destination = destination;
    this.health = health;
  }

  @ModelAttribute
  void frame(HttpServletRequest req, Model m) {
    m.addAttribute("viewer", req.getAttribute("viewer"));
    m.addAttribute("origin", destination.origin);
    m.addAttribute("home", false);
    m.addAttribute(
        "description", "Manage your short links, visibility and click analytics with Trim.");
  }

  @GetMapping("/")
  String home(Model m) {
    m.addAttribute("title", "Free URL Shortener, QR Codes & Link Analytics");
    m.addAttribute("verification", verification);
    m.addAttribute(
        "description",
        "Create short links and QR codes for free with Trim. Customize URLs, manage access and"
            + " follow click trends in one dashboard.");
    m.addAttribute("home", true);
    m.addAttribute("guestDays", service.guestDays);
    return "home";
  }

  private void error(Failure ex, Model m, HttpServletResponse res) {
    m.addAttribute("message", ex.getMessage());
    res.setStatus(ex.status);
    if (ex.retry > 0) res.setHeader("Retry-After", "" + ex.retry);
  }

  @PostMapping("/shorten")
  String shorten(
      @RequestParam String originalUrl,
      @RequestAttribute(required = false) Viewer viewer,
      HttpServletRequest req,
      HttpServletResponse res,
      Model m) {
    try {
      m.addAttribute(
          "created", api.create(viewer, new Create(originalUrl, null, false, null), req));
    } catch (Failure ex) {
      error(ex, m, res);
      m.addAttribute("input", originalUrl);
    }
    return home(m);
  }

  @GetMapping({"/login", "/register"})
  String auth(HttpServletRequest req, Model m) {
    boolean signup = req.getRequestURI().equals("/register");
    m.addAttribute("signup", signup);
    m.addAttribute("title", signup ? "Create an account" : "Sign in");
    return "auth";
  }

  @PostMapping("/register")
  String register(
      @Valid @ModelAttribute Directory.Registration data,
      BindingResult result,
      HttpServletRequest req,
      HttpServletResponse res,
      Model m) {
    try {
      if (result.hasErrors())
        throw Failure.invalid(
            "Enter your name, a valid email and a password with 10–72 characters.");
      api.register(data, req);
      return "redirect:/login?registered";
    } catch (Failure ex) {
      error(ex, m, res);
      return auth(req, m);
    }
  }

  @PostMapping("/login")
  String login(
      @Valid @ModelAttribute Directory.Login data,
      BindingResult result,
      HttpServletRequest req,
      HttpServletResponse res,
      Model m) {
    try {
      if (result.hasErrors()) throw Failure.invalid("Enter your email and password.");
      api.login(data, req, res);
      return "redirect:/dashboard";
    } catch (Failure ex) {
      error(ex, m, res);
      return auth(req, m);
    }
  }

  @PostMapping("/logout")
  String logout(HttpServletRequest req) {
    api.logout(req);
    return "redirect:/";
  }

  private String page(Model m, String title, String section) {
    m.addAttribute("title", title);
    m.addAttribute("section", section);
    return "desk";
  }

  @GetMapping({"/dashboard", "/links", "/admin", "/admin/users", "/admin/logs"})
  String list(
      @RequestAttribute Viewer viewer,
      HttpServletRequest req,
      Model m,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String filter,
      @RequestParam(defaultValue = "newest") String sort,
      @RequestParam(defaultValue = "0") int page) {
    String path = req.getRequestURI();
    boolean admin = path.startsWith("/admin");
    Query query = new Query(q, filter, sort, page, 10);
    m.addAttribute("path", path);
    m.addAttribute("search", query);
    if (path.equals("/admin/users")) {
      m.addAttribute("records", reports.users(viewer, query));
      return page(m, "Accounts", "users");
    }
    if (path.equals("/admin/logs")) {
      m.addAttribute("records", reports.logs(viewer, query));
      return page(m, "Audit log", "logs");
    }
    if (!path.equals("/links")) chart(m, reports.stats(viewer, null, 7, admin));
    if (admin) m.addAttribute("health", health.health().getStatus().getCode());
    m.addAttribute("records", reports.links(viewer, query, admin));
    return page(
        m,
        admin ? "Administration" : path.equals("/links") ? "My Links" : "Dashboard",
        admin ? "admin" : path.substring(1));
  }

  private void chart(Model m, Stats stats) {
    m.addAttribute("stats", stats);
    var data = stats.daily();
    double peak = Math.max(1, data.stream().mapToLong(Point::clicks).max().orElse(1));
    m.addAttribute("peak", (long) peak);
    m.addAttribute(
        "points",
        IntStream.range(0, data.size())
            .mapToObj(
                i ->
                    (600 * i / Math.max(1, data.size() - 1))
                        + ","
                        + (150 - (int) (data.get(i).clicks() * 140 / peak)))
            .collect(Collectors.joining(" ")));
  }

  @GetMapping("/analytics")
  String analytics(
      Model m,
      @RequestAttribute Viewer viewer,
      @RequestParam(required = false) Long id,
      @RequestParam(defaultValue = "7") int days) {
    chart(m, reports.stats(viewer, id, days, false));
    if (id != null) m.addAttribute("link", reports.one(viewer, id));
    m.addAttribute("days", days);
    return page(m, "Analytics", "analytics");
  }

  @GetMapping("/create")
  String create(Model m) {
    return page(m, "Create Link", "create");
  }

  @GetMapping("/links/{id}/edit")
  String edit(Model m, @RequestAttribute Viewer viewer, @PathVariable long id) {
    m.addAttribute("link", reports.one(viewer, id));
    return page(m, "Edit link", "edit");
  }

  @PostMapping("/save")
  String save(
      @RequestAttribute Viewer viewer,
      Model m,
      @RequestParam(required = false) Long id,
      @RequestParam String originalUrl,
      @RequestParam(defaultValue = "") String alias,
      @RequestParam(defaultValue = "false") boolean privacy,
      @RequestParam(defaultValue = "false") boolean active,
      @RequestParam(defaultValue = "") String expiry,
      HttpServletRequest req,
      HttpServletResponse res) {
    try {
      Instant end = null;
      try {
        if (!expiry.isBlank()) end = LocalDateTime.parse(expiry).toInstant(ZoneOffset.UTC);
      } catch (DateTimeException ex) {
        throw Failure.invalid("Enter a valid UTC date and time.");
      }
      if (id != null) {
        service.change(
            viewer, id, new Patch(originalUrl, privacy, active, end, end == null), false);
        return "redirect:/links";
      }
      m.addAttribute(
          "created", api.create(viewer, new Create(originalUrl, alias, privacy, end), req));
    } catch (Failure ex) {
      error(ex, m, res);
      if (id != null) return edit(m, viewer, id);
    }
    return create(m);
  }

  @PostMapping("/links/{id}/delete")
  String delete(@RequestAttribute Viewer viewer, @PathVariable long id) {
    api.delete(viewer, id);
    return "redirect:/links";
  }

  @PostMapping("/admin/links/{id}")
  String block(
      @RequestAttribute Viewer viewer, @PathVariable long id, @RequestParam boolean active) {
    service.moderate(viewer, id, active);
    return "redirect:/admin";
  }

  @PostMapping("/admin/users/{id}")
  String enable(
      @RequestAttribute Viewer viewer, @PathVariable long id, @RequestParam boolean active) {
    accounts.enable(viewer, id, active);
    return "redirect:/admin/users";
  }

  @GetMapping("/settings")
  String settings(Model m) {
    return page(m, "Settings", "settings");
  }

  @PostMapping("/settings")
  String rename(@RequestAttribute Viewer viewer, @RequestParam String name) {
    accounts.rename(viewer, name);
    return "redirect:/settings?saved";
  }

  private String cell(String value) {
    String safe = value.matches("^[=+@-].*") ? "'" + value : value;
    return "\"" + safe.replace("\"", "\"\"") + "\"";
  }

  @GetMapping("/export")
  void export(
      @RequestAttribute Viewer viewer,
      @RequestParam(required = false) Long id,
      @RequestParam(required = false) Integer days,
      HttpServletResponse res)
      throws java.io.IOException {
    res.setContentType("text/csv;charset=UTF-8");
    res.setHeader("Content-Disposition", "attachment; filename=Trim.csv");
    var out = res.getWriter();
    if (days != null) {
      var stats = reports.stats(viewer, id, days, false);
      out.println("day_utc,clicks");
      stats.daily().forEach(p -> out.println(p.day() + "," + p.clicks()));
    } else {
      out.println("url,short_url,clicks,private,status,created_at,expires_at");
      int page = 0;
      Page<Link.View> batch;
      do {
        batch = reports.links(viewer, new Query("", "", "oldest", page++, 100), false);
        for (var l : batch.items())
          out.println(
              cell(l.originalUrl())
                  + ","
                  + cell(l.shortUrl())
                  + ","
                  + l.clicks()
                  + ","
                  + l.isPrivate()
                  + ","
                  + l.status()
                  + ","
                  + l.createdAt()
                  + ","
                  + Objects.toString(l.expiresAt(), ""));
      } while (page < batch.pages());
    }
  }
}
