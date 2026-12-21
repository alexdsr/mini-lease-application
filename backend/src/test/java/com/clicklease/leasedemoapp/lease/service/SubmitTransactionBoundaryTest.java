package com.clicklease.leasedemoapp.lease.service;

import com.clicklease.leasedemoapp.PostgresContainerTest;
import com.clicklease.leasedemoapp.lease.bureau.CreditBureauClient;
import com.clicklease.leasedemoapp.lease.bureau.CreditCheckResult;
import com.clicklease.leasedemoapp.lease.bureau.HttpCreditBureauClient;
import com.clicklease.leasedemoapp.lease.domain.ApplicationStatus;
import com.clicklease.leasedemoapp.lease.domain.LeaseAmount;
import com.clicklease.leasedemoapp.lease.domain.LeaseApplication;
import com.clicklease.leasedemoapp.lease.domain.TaxId;
import com.clicklease.leasedemoapp.mockbureau.CallCounter;
import com.clicklease.leasedemoapp.mockbureau.MockBureauMode;
import com.clicklease.leasedemoapp.mockbureau.MockCreditBureau;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** The bureau call (submit and retry) happens with no database transaction open on the calling thread. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(SubmitTransactionBoundaryTest.RecordingConfig.class)
class SubmitTransactionBoundaryTest extends PostgresContainerTest {

    @Autowired
    private LeaseApplicationService service;

    @Autowired
    private RecordingBureauClient recorder;

    @Autowired
    private MockCreditBureau mock;

    @Autowired
    private CallCounter counter;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @AfterEach
    void resetMode() {
        mock.setMode(MockBureauMode.RANDOM);
    }

    @Test
    void noTransactionIsActiveDuringBureauCall() {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();
        recorder.transactionActive.clear();
        SubmitCommand command = new SubmitCommand("Acme LLC", "Jane Doe", "jane@acme.test",
                new TaxId("55-5555555"), "Espresso machine", new LeaseAmount(10_000));

        SubmitResult result = service.submit(UUID.randomUUID(), command);

        assertThat(result.application().status()).isEqualTo(ApplicationStatus.APPROVED);
        assertThat(recorder.transactionActive).containsExactly(false);
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void noTransactionIsActiveDuringRetryBureauCall() {
        mock.setMode(MockBureauMode.FAIL);
        SubmitCommand command = new SubmitCommand("Acme LLC", "Jane Doe", "jane@acme.test",
                new TaxId("55-5555555"), "Espresso machine", new LeaseAmount(10_000));
        long id = service.submit(UUID.randomUUID(), command).application().id();
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();
        recorder.transactionActive.clear();

        LeaseApplication retried = service.retry(id);

        assertThat(retried.status()).isEqualTo(ApplicationStatus.APPROVED);
        assertThat(recorder.transactionActive).containsExactly(false);
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void detectorSeesATransactionWhenOneIsOpen() {
        // Guards against a vacuous check: the same probe reports true inside a transaction.
        Boolean active = transactionTemplate.execute(status ->
                TransactionSynchronizationManager.isActualTransactionActive());

        assertThat(active).isTrue();
    }

    /** Delegates to the real HTTP adapter and records whether a transaction was active. */
    static class RecordingBureauClient implements CreditBureauClient {

        final List<Boolean> transactionActive = new CopyOnWriteArrayList<>();
        private final CreditBureauClient delegate;

        RecordingBureauClient(CreditBureauClient delegate) {
            this.delegate = delegate;
        }

        @Override
        public CreditCheckResult check(TaxId taxId) {
            transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive());
            return delegate.check(taxId);
        }
    }

    @TestConfiguration
    static class RecordingConfig {

        @Bean
        @Primary
        RecordingBureauClient recordingBureauClient(HttpCreditBureauClient real) {
            return new RecordingBureauClient(real);
        }
    }
}
