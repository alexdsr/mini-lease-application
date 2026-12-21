package com.clicklease.leasedemoapp.lease.domain;

/** Requested lease amount in whole US dollars, 500 to 50,000 inclusive. */
public record LeaseAmount(int usd) {

    public static final int MIN_USD = 500;
    public static final int MAX_USD = 50_000;
    /** Amounts above this need the higher credit score threshold. */
    public static final int STANDARD_LIMIT_USD = 25_000;

    public LeaseAmount {
        if (usd < MIN_USD || usd > MAX_USD) {
            throw new InvalidDomainValueException("Amount must be between $500 and $50,000");
        }
    }

    /** True when the amount is over $25,000. The only place this boundary is compared. */
    public boolean isOverStandardLimit() {
        return usd > STANDARD_LIMIT_USD;
    }
}
