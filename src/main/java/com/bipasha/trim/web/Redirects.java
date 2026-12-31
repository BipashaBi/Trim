package com.bipasha.trim.web;

import com.bipasha.trim.analytics.Clicks;
import com.bipasha.trim.domain.*;
import com.bipasha.trim.domain.Account.Viewer;
import com.bipasha.trim.ratelimit.RateLimiter;
import com.google.zxing.*;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
public class Redirects {
  private final LinkService links;
  private final Clicks clicks;
  private final Destination base;
  private final RateLimiter limiter;
  private final MeterRegistry metrics;

  public Redirects(
      LinkService links,
      Clicks clicks,
      Destination base,
      RateLimiter limiter,
      MeterRegistry metrics) {
    this.links = links;
    this.clicks = clicks;
    this.base = base;
    this.limiter = limiter;
    this.metrics = metrics;
  }

  @GetMapping("/s/{code}")
  public ResponseEntity<Void> redirect(
      @PathVariable String code,
      @RequestAttribute(required = false) Viewer viewer,
      HttpServletRequest req) {
    return metrics
        .timer("trim.redirect")
        .record(
            () -> {
              limiter.check("redirect", viewer, req);
              var redirect = links.resolve(code, viewer);
              if ("GET".equals(req.getMethod())) clicks.record(redirect.id(), req);
              return ResponseEntity.status(302)
                  .location(URI.create(redirect.target()))
                  .cacheControl(CacheControl.noStore())
                  .build();
            });
  }

  @GetMapping(value = "/s/{code}/qr", produces = "image/png")
  public ResponseEntity<byte[]> qr(
      @PathVariable String code,
      @RequestAttribute(required = false) Viewer viewer,
      HttpServletRequest req)
      throws Exception {
    limiter.check("redirect", viewer, req);
    links.resolve(code, viewer);
    var bits =
        new MultiFormatWriter().encode(base.origin + "/s/" + code, BarcodeFormat.QR_CODE, 384, 384);
    var out = new ByteArrayOutputStream();
    MatrixToImageWriter.writeToStream(bits, "PNG", out);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .header("Content-Disposition", "attachment; filename=Trim-" + code + ".png")
        .body(out.toByteArray());
  }

  @GetMapping(value = "/robots.txt", produces = "text/plain")
  String robots() {
    return "User-agent: *\nDisallow: /api/\nDisallow: /admin\nDisallow: /s/\nSitemap: "
        + base.origin
        + "/sitemap.xml\n";
  }

  @GetMapping(value = "/sitemap.xml", produces = "application/xml")
  String sitemap() {
    return "<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\"><url><loc>"
        + base.origin
        + "/</loc></url></urlset>";
  }
}
