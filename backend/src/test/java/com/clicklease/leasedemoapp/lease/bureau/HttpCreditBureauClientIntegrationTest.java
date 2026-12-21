package com.clicklease.leasedemoapp.lease.bureau;

import com.clicklease.leasedemoapp.PostgresContainerTest;
import com.clicklease.leasedemoapp.lease.domain.BureauFailure;
import com.clicklease.leasedemoapp.lease.domain.CreditScore;
import com.clicklease.leasedemoapp.lease.domain.TaxId;
import com.clicklease.leasedemoapp.mockbureau.CallCounter;
import com.clicklease.leasedemoapp.mockbureau.MockBureauMode;
import com.clicklease.leasedemoapp.mockbureau.MockCreditBureau;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Spring-wired adapter against the real mock bureau over HTTP, in each forced mode. Each test
 * asserts the mock counted exactly one call, proving the request reached it on the random port.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HttpCreditBureauClientIntegrationTest extends PostgresContainerTest {

    private static final TaxId TAX_ID = new TaxId("12-3456789");

    @Autowired
    private CreditBureauClient client;

    @Autowired
    private MockCreditBureau mock;

    @Autowired
    private CallCounter counter;

    @AfterEach
    void resetMode() {
        mock.setMode(MockBureauMode.RANDOM);
    }

    @Test
    void successModeReturnsTheMocksScore() {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();

        CreditCheckResult result = client.check(TAX_ID);

        assertThat(result).isEqualTo(new CreditCheckResult.Success(new CreditScore(466)));
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void failModeIsUnavailableWithError() {
        mock.setMode(MockBureauMode.FAIL);
        long before = counter.calls();

        CreditCheckResult result = client.check(TAX_ID);

        assertThat(result).isEqualTo(new CreditCheckResult.Unavailable(BureauFailure.ERROR));
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void slowModeLateSuccessIsIgnoredAndTimesOutWithinTheDeadline() {
        mock.setMode(MockBureauMode.SLOW); // answers 200 with a valid score, but after 3 s
        long before = counter.calls();

        long start = System.nanoTime();
        CreditCheckResult result = client.check(TAX_ID);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(result).isEqualTo(new CreditCheckResult.Unavailable(BureauFailure.TIMEOUT));
        assertThat(elapsed).isBetween(Duration.ofMillis(2_000), Duration.ofMillis(2_500));
        assertThat(counter.calls()).isEqualTo(before + 1);
    }
}
