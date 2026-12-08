package com.example.hardwarestore.common.exception;

import org.springframework.http.HttpStatus;

/** 400 - a business rule was broken, e.g. "Not enough stock for product X". */
public class BadRequestException extends ApiException {

    public BadRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
