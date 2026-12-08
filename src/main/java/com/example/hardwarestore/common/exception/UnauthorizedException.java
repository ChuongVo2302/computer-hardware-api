package com.example.hardwarestore.common.exception;

import org.springframework.http.HttpStatus;

/** 401 - credentials or token are wrong, e.g. "Invalid email or password". */
public class UnauthorizedException extends ApiException {

    public UnauthorizedException(String message) {
        super(HttpStatus.UNAUTHORIZED, message);
    }
}
