package com.vms.exception;

/** The request is well-formed but the current state of the fleet does not allow it. Mapped to HTTP 422. */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }
}
