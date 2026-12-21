package com.clicklease.leasedemoapp.lease.service;

/** The application exists but cannot be claimed for a retry (already decided, or a retry is running). */
public class RetryNotAllowedException extends RuntimeException {

    public RetryNotAllowedException() {
        super("This application can't be retried right now: it's either already decided or a retry is in progress.");
    }
}
