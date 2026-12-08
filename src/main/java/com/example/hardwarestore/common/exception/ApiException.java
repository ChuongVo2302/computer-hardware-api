package com.example.hardwarestore.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Base class for errors we throw on purpose from the service layer.
 * Each subclass maps to one HTTP status, and {@link GlobalExceptionHandler}
 * turns it into an {@link ErrorResponse}.
 */
@Getter
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
}
