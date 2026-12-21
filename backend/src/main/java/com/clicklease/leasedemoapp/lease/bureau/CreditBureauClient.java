package com.clicklease.leasedemoapp.lease.bureau;

import com.clicklease.leasedemoapp.lease.domain.TaxId;

/** Port to the credit bureau. Implementations never throw: every problem becomes {@code Unavailable}. */
public interface CreditBureauClient {

    CreditCheckResult check(TaxId taxId);
}
