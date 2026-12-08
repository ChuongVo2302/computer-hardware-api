package com.example.hardwarestore.common.exception;

import org.springframework.http.HttpStatus;

/** 404 - e.g. "Product not found with slug 'rtx-9090'". */
public class ResourceNotFoundException extends ApiException {

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message);
    }

    public ResourceNotFoundException(String resource, String field, Object value) {
        this("%s not found with %s '%s'".formatted(resource, field, value));
    }
}
