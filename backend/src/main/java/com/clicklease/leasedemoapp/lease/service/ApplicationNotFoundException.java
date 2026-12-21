package com.clicklease.leasedemoapp.lease.service;

/** No application matches the requested id or idempotency key. */
public class ApplicationNotFoundException extends RuntimeException {

    public ApplicationNotFoundException() {
        super("Application not found");
    }
}
