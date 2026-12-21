package com.clicklease.leasedemoapp.lease.domain;

/** Credit score returned by the bureau, 300 to 850 inclusive. */
public record CreditScore(int value) {

    public static final int MIN = 300;
    public static final int MAX = 850;

    public CreditScore {
        if (value < MIN || value > MAX) {
            throw new InvalidDomainValueException("Credit score must be between 300 and 850");
        }
    }
}
