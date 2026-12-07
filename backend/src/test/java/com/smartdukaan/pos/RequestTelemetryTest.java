package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.*;

class RequestTelemetryTest {

  @Test
  void logsOnlyAllowlistedMetadataAndGeneratesItsOwnRequestId() throws Exception {
    Logger logger = (Logger) LoggerFactory.getLogger(RequestTelemetry.class);
    var logs = new ListAppender<ILoggingEvent>();
    logs.start();
    logger.addAppender(logs);
    try {
      var request = new MockHttpServletRequest(
        "POST",
        "/customer/private-value"
      );
      request.addHeader("Cookie", "secret-session");
      request.addHeader("X-Request-ID", "attacker-value");
      request.setContent("private-password".getBytes());
      var response = new MockHttpServletResponse();
      new RequestTelemetry().doFilter(request, response, (q, r) ->
        ((jakarta.servlet.http.HttpServletResponse) r).setStatus(409)
      );
      assertThat(response.getHeader("X-Request-ID")).matches("[0-9a-f-]{36}");
      assertThat(MDC.get("requestId")).isNull();
      assertThat(logs.list).hasSize(1);
      assertThat(logs.list.getFirst().getFormattedMessage()).doesNotContain(
        "private",
        "secret",
        "attacker"
      );
      assertThat(logs.list.getFirst().getKeyValuePairs().toString())
        .contains("409")
        .doesNotContain("private", "secret", "attacker");
    } finally {
      logger.detachAppender(logs);
    }
  }

  @Test
  void unexpectedErrorsDoNotExposeExceptionText() {
    var result = new ApiException().unexpected(
      new RuntimeException("private-password")
    );
    assertThat(result.getStatusCode().value()).isEqualTo(500);
    assertThat(result.getBody().toString()).doesNotContain("private-password");
  }
}
