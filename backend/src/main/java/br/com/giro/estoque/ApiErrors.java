package br.com.giro.estoque;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingRequestHeaderException;

import java.util.Map;

@RestControllerAdvice
class ApiErrors {
    static class Rule extends RuntimeException {
        final HttpStatus status;
        Rule(HttpStatus status, String message) {
            super(message);
            this.status = status;
        }
    }

    static Rule missing(String message) { return new Rule(HttpStatus.NOT_FOUND, message); }
    static Rule conflict(String message) { return new Rule(HttpStatus.CONFLICT, message); }
    static Rule invalid(String message) { return new Rule(HttpStatus.BAD_REQUEST, message); }

    @ExceptionHandler(Rule.class)
    ResponseEntity<Map<String, String>> rule(Rule error) {
        return ResponseEntity.status(error.status).body(Map.of("message", error.getMessage()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            HandlerMethodValidationException.class, MethodArgumentTypeMismatchException.class,
            MissingRequestHeaderException.class})
    ResponseEntity<Map<String, String>> invalidInput() {
        return rule(invalid("Confira os campos obrigatórios, os limites e as quantidades inteiras."));
    }
}
