package com.smartdukaan.pos;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
class ApiException {

  @ExceptionHandler(
    org.springframework.web.server.ResponseStatusException.class
  )
  ResponseEntity<?> status(
    org.springframework.web.server.ResponseStatusException e
  ) {
    return ResponseEntity.status(e.getStatusCode()).body(
      java.util.Map.of(
        "message",
        e.getReason() == null ? "Request rejected" : e.getReason()
      )
    );
  }

  @ExceptionHandler({
    MethodArgumentNotValidException.class,
    org.springframework.http.converter.HttpMessageNotReadableException.class,
    IllegalArgumentException.class,
  })
  ResponseEntity<?> invalid(Exception e) {
    return ResponseEntity.badRequest().body(
      java.util.Map.of("message", "Check the submitted fields and try again.")
    );
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<?> conflict(Exception e) {
    return ResponseEntity.status(409).body(
      java.util.Map.of(
        "message",
        "This operation conflicts with existing data or an integrity constraint. Refresh the record before retrying."
      )
    );
  }

  @ExceptionHandler(org.springframework.web.ErrorResponseException.class)
  ResponseEntity<?> framework(
    org.springframework.web.ErrorResponseException e
  ) {
    return ResponseEntity.status(e.getStatusCode()).body(
      java.util.Map.of("message", "Request rejected.")
    );
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<?> unexpected(Exception e) {
    if (
      e instanceof org.springframework.web.ErrorResponse response
    ) return ResponseEntity.status(response.getStatusCode()).body(
      java.util.Map.of("message", "Request rejected.")
    );
    // Do not pass exception text/stack traces: SQL failures can embed personal data.
    org.slf4j.LoggerFactory.getLogger(ApiException.class)
      .atError()
      .addKeyValue("event", "request_failed")
      .addKeyValue("errorType", e.getClass().getSimpleName())
      .log(
        "Request failed; inspect the request ID and monitored service health."
      );
    return ResponseEntity.internalServerError().body(
      java.util.Map.of(
        "message",
        "The request could not be completed. Contact support with the request ID."
      )
    );
  }
}
