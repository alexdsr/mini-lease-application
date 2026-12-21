package com.clicklease.leasedemoapp.lease.bureau;

import com.clicklease.leasedemoapp.lease.domain.BureauFailure;
import com.clicklease.leasedemoapp.lease.domain.CreditScore;

/** Outcome of one bureau call: a valid score, or the reason there is none. */
public sealed interface CreditCheckResult {

    record Success(CreditScore score) implements CreditCheckResult {
    }

    record Unavailable(BureauFailure reason) implements CreditCheckResult {
    }
}
