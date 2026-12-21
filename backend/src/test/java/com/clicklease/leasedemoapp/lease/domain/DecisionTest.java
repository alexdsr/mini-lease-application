package com.clicklease.leasedemoapp.lease.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class DecisionTest {

    private static final CreditScore SCORE = new CreditScore(700);

    @ParameterizedTest
    @EnumSource(value = ApplicationStatus.class, names = {"APPROVED", "DECLINED"})
    void approvedAndDeclinedRequireScore(ApplicationStatus status) {
        assertThatThrownBy(() -> new Decision(status, null, "reason"))
                .isInstanceOf(InvalidDomainValueException.class);
    }

    @ParameterizedTest
    @EnumSource(value = ApplicationStatus.class, names = {"APPROVED", "DECLINED"})
    void approvedAndDeclinedAcceptScore(ApplicationStatus status) {
        assertThatCode(() -> new Decision(status, SCORE, "reason")).doesNotThrowAnyException();
    }

    @Test
    void pendingRejectsScore() {
        assertThatThrownBy(() -> new Decision(ApplicationStatus.PENDING, SCORE, "reason"))
                .isInstanceOf(InvalidDomainValueException.class);
    }

    @Test
    void pendingAcceptsNoScore() {
        assertThatCode(() -> new Decision(ApplicationStatus.PENDING, null, "reason"))
                .doesNotThrowAnyException();
    }

    @Test
    void processingIsRejectedWithScore() {
        assertThatThrownBy(() -> new Decision(ApplicationStatus.PROCESSING, SCORE, "reason"))
                .isInstanceOf(InvalidDomainValueException.class);
    }

    @Test
    void processingIsRejectedWithoutScore() {
        assertThatThrownBy(() -> new Decision(ApplicationStatus.PROCESSING, null, "reason"))
                .isInstanceOf(InvalidDomainValueException.class);
    }

    @Test
    void nullStatusIsRejected() {
        assertThatThrownBy(() -> new Decision(null, SCORE, "reason"))
                .isInstanceOf(InvalidDomainValueException.class);
    }
}
