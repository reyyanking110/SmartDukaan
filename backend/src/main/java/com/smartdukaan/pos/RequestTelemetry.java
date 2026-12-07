package com.smartdukaan.pos;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Allowlisted telemetry: no paths, query strings, headers, bodies, identities or error text. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestTelemetry extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(
    RequestTelemetry.class
  );

  @Override
  protected void doFilterInternal(
    HttpServletRequest request,
    HttpServletResponse response,
    FilterChain chain
  ) throws ServletException, IOException {
    String id = UUID.randomUUID().toString();
    long start = System.nanoTime();
    response.setHeader("X-Request-ID", id);
    MDC.put("requestId", id);
    try {
      chain.doFilter(request, response);
    } finally {
      log
        .atInfo()
        .addKeyValue("event", "http_request")
        .addKeyValue("status", response.getStatus())
        .addKeyValue("durationMs", (System.nanoTime() - start) / 1_000_000)
        .log("Request completed");
      MDC.remove("requestId");
    }
  }
}
