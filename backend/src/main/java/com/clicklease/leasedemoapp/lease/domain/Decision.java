package com.clicklease.leasedemoapp.lease.domain;

/**
 * Outcome of a credit decision. APPROVED and DECLINED carry a score; PENDING has none.
 * PROCESSING is not a decision and is rejected.
 */
public record Decision(ApplicationStatus status, CreditScore score, String reason) {

    public Decision {
        if (status == null) {
            throw new InvalidDomainValueException("Decision status is required");
        }
        if (reason == null || reason.isBlank()) {
            throw new InvalidDomainValueException("Decision reason is required");
        }
        switch (status) {
            case APPROVED, DECLINED -> {
                if (score == null) {
                    throw new InvalidDomainValueException(status + " decision requires a credit score");
                }
            }
            case PENDING -> {
                if (score != null) {
                    throw new InvalidDomainValueException("PENDING decision must not have a credit score");
                }
            }
            case PROCESSING -> throw new InvalidDomainValueException("PROCESSING is not a decision");
        }
    }
}
