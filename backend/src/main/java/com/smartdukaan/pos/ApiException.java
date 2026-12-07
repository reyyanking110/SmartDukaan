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
}
