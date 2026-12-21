package com.clicklease.leasedemoapp.lease.domain;

/**
 * Pure credit decision rules:
 * score >= 650 and amount <= $25,000 -> APPROVED;
 * score >= 700 and amount > $25,000 -> APPROVED;
 * otherwise DECLINED; bureau unavailable -> PENDING.
 */
public final class DecisionPolicy {

    static final int STANDARD_MIN_SCORE = 650;
    static final int HIGH_AMOUNT_MIN_SCORE = 700;

    private DecisionPolicy() {
    }

    public static Decision decide(CreditScore score, LeaseAmount amount) {
        if (score == null || amount == null) {
            throw new InvalidDomainValueException("Score and amount are required");
        }
        boolean high = amount.isOverStandardLimit();
        int threshold = high ? HIGH_AMOUNT_MIN_SCORE : STANDARD_MIN_SCORE;
        String band = high ? "for amounts over $25,000." : "for amounts up to $25,000.";
        int s = score.value();
        if (s >= threshold) {
            return new Decision(ApplicationStatus.APPROVED, score,
                    "Approved: credit score " + s + " meets the " + threshold + " minimum " + band);
        }
        return new Decision(ApplicationStatus.DECLINED, score,
                "Declined: credit score " + s + " is below the " + threshold + " minimum " + band);
    }

    public static Decision bureauUnavailable(BureauFailure failure) {
        if (failure == null) {
            throw new InvalidDomainValueException("Bureau failure type is required");
        }
        String reason = switch (failure) {
            case TIMEOUT -> "Pending: the credit bureau did not respond within 2 seconds. Use Retry decision.";
            case ERROR -> "Pending: the credit bureau returned an error. Use Retry decision.";
        };
        return new Decision(ApplicationStatus.PENDING, null, reason);
    }
}
