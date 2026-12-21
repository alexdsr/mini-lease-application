package com.clicklease.leasedemoapp.lease.domain;

/** Why the credit bureau could not give a score. Selects the Pending reason text. */
public enum BureauFailure {
    /** No response within the 2-second deadline. */
    TIMEOUT,
    /** Error response, connection failure, malformed body or out-of-range score. */
    ERROR
}
