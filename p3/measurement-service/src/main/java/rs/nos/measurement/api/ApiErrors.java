package rs.nos.measurement.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice
public class ApiErrors {
  @ExceptionHandler({
    IllegalArgumentException.class,
    MethodArgumentNotValidException.class,
    HandlerMethodValidationException.class
  })
  ResponseEntity<ProblemDetail> badRequest(Exception error) {
    String detail;
    if (error instanceof MethodArgumentNotValidException invalid) {
      detail =
          invalid.getBindingResult().getAllErrors().stream()
              .map(e -> e.getDefaultMessage())
              .reduce((a, b) -> a + "; " + b)
              .orElse("Invalid request");
    } else if (error instanceof HandlerMethodValidationException) {
      detail = "Invalid query parameter";
    } else {
      detail = error.getMessage();
    }
    return ResponseEntity.badRequest()
        .body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail));
  }
}
