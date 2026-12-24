package com.cymbalvault.shared.presentation;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.DomainException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Maps failures to RFC 9457 problem details carrying a stable {@code code} property. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  record FieldProblem(String field, String message) {}

  @ExceptionHandler
  ProblemDetail handle(DomainException exception) {
    HttpStatus status =
        switch (exception) {
          case NotFoundException _ -> HttpStatus.NOT_FOUND;
          case ConflictException _ -> HttpStatus.CONFLICT;
          case RuleViolationException _ -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    return problem(status, exception.code(), exception.getMessage());
  }

  @ExceptionHandler
  ProblemDetail handle(OptimisticLockingFailureException exception) {
    return problem(
        HttpStatus.CONFLICT, "stale_version", "This record was changed in the meantime. Reload it");
  }

  /** Backstop for races that slip past the application's own duplicate and usage checks. */
  @ExceptionHandler
  ProblemDetail handle(DataIntegrityViolationException exception) {
    log.warn("Database constraint rejected a request", exception);
    return problem(
        HttpStatus.CONFLICT, "integrity_conflict", "The change conflicts with existing data");
  }

  @ExceptionHandler
  ProblemDetail handle(Exception exception) {
    log.error("Unhandled failure", exception);
    return problem(
        HttpStatus.INTERNAL_SERVER_ERROR, "internal_error", "Something went wrong on the server");
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException exception,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    ProblemDetail body = problem(status, "validation_failed", "Some fields are not valid");
    List<FieldProblem> errors =
        exception.getFieldErrors().stream()
            .map(error -> new FieldProblem(error.getField(), error.getDefaultMessage()))
            .toList();
    body.setProperty("errors", errors);
    return handleExceptionInternal(exception, body, headers, status, request);
  }

  private static ProblemDetail problem(HttpStatusCode status, String code, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("code", code);
    return problem;
  }
}
