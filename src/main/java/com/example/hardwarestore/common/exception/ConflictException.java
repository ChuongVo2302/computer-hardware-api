package com.example.hardwarestore.common.exception;

import org.springframework.http.HttpStatus;

/** 409 - the request clashes with current data, e.g. "Email is already registered". */
public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, message);
    }
}
