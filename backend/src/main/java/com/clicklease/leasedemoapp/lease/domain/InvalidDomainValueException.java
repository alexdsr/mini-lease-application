package com.clicklease.leasedemoapp.lease.domain;

/**
 * Thrown when a domain value is invalid. Messages are fixed text and never echo the input,
 * so a rejected Tax ID can't leak through logs or error responses.
 */
public class InvalidDomainValueException extends IllegalArgumentException {

    public InvalidDomainValueException(String message) {
        super(message);
    }
}
