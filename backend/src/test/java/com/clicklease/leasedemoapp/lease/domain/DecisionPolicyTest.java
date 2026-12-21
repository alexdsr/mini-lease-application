package com.clicklease.leasedemoapp.lease.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DecisionPolicyTest {

    @ParameterizedTest(name = "score {0}, amount {1} -> {2}")
    @CsvSource(delimiter = '|', textBlock = """
        649 | 10000 | DECLINED | Declined: credit score 649 is below the 650 minimum for amounts up to $25,000.
        650 | 10000 | APPROVED | Approved: credit score 650 meets the 650 minimum for amounts up to $25,000.
        650 | 25000 | APPROVED | Approved: credit score 650 meets the 650 minimum for amounts up to $25,000.
        650 | 25001 | DECLINED | Declined: credit score 650 is below the 700 minimum for amounts over $25,000.
        699 | 25001 | DECLINED | Declined: credit score 699 is below the 700 minimum for amounts over $25,000.
        700 | 25001 | APPROVED | Approved: credit score 700 meets the 700 minimum for amounts over $25,000.
        300 |   500 | DECLINED | Declined: credit score 300 is below the 650 minimum for amounts up to $25,000.
        850 | 50000 | APPROVED | Approved: credit score 850 meets the 700 minimum for amounts over $25,000.
        """)
    void decidesAtBoundaries(int score, int amount, ApplicationStatus expectedStatus, String expectedReason) {
        Decision decision = DecisionPolicy.decide(new CreditScore(score), new LeaseAmount(amount));

        assertThat(decision.status()).isEqualTo(expectedStatus);
        assertThat(decision.score()).isEqualTo(new CreditScore(score));
        assertThat(decision.reason()).isEqualTo(expectedReason);
    }

    @Test
    void timeoutIsPendingWithoutScore() {
        Decision decision = DecisionPolicy.bureauUnavailable(BureauFailure.TIMEOUT);

        assertThat(decision.status()).isEqualTo(ApplicationStatus.PENDING);
        assertThat(decision.score()).isNull();
        assertThat(decision.reason())
                .isEqualTo("Pending: the credit bureau did not respond within 2 seconds. Use Retry decision.");
    }

    @Test
    void errorIsPendingWithoutScore() {
        Decision decision = DecisionPolicy.bureauUnavailable(BureauFailure.ERROR);

        assertThat(decision.status()).isEqualTo(ApplicationStatus.PENDING);
        assertThat(decision.score()).isNull();
        assertThat(decision.reason())
                .isEqualTo("Pending: the credit bureau returned an error. Use Retry decision.");
    }
}
