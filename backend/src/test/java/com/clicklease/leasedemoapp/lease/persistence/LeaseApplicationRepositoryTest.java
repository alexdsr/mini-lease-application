package com.clicklease.leasedemoapp.lease.persistence;

import com.clicklease.leasedemoapp.PostgresContainerTest;
import com.clicklease.leasedemoapp.lease.domain.ApplicationStatus;
import com.clicklease.leasedemoapp.lease.domain.LeaseApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Guarded write queries against real Postgres. Each test runs in a rolled-back transaction. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class LeaseApplicationRepositoryTest extends PostgresContainerTest {

    @Autowired
    private LeaseApplicationRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void emptyTable() {
        jdbc.update("DELETE FROM lease_application");
    }

    private Optional<Long> insert(UUID key, int amountUsd) {
        return repository.insertIfAbsent(key, "Acme LLC", "Jane Doe", "jane@acme.test",
                "12-3456789", "Espresso machine", amountUsd);
    }

    private long insertNew() {
        return insert(UUID.randomUUID(), 10_000).orElseThrow();
    }

    private void setStatus(long id, ApplicationStatus status) {
        jdbc.update("UPDATE lease_application SET status = ? WHERE id = ?", status.name(), id);
    }

    private LeaseApplication reload(long id) {
        return repository.findById(id).orElseThrow();
    }

    // --- insertIfAbsent ---

    @Test
    void duplicateKeyReturnsEmptyAndKeepsOneRow() {
        UUID key = UUID.randomUUID();

        Optional<Long> first = insert(key, 10_000);
        Optional<Long> second = insert(key, 20_000);

        assertThat(first).isPresent();
        assertThat(second).isEmpty();
        assertThat(repository.count()).isEqualTo(1);
        assertThat(repository.findByIdempotencyKey(key)).get()
                .extracting(LeaseApplication::id).isEqualTo(first.get());
    }

    // --- claimForRetry ---

    @Test
    void claimForRetryClaimsPendingAndCountsAttempt() {
        long id = insertNew();
        setStatus(id, ApplicationStatus.PENDING);

        assertThat(repository.claimForRetry(id)).isEqualTo(1);

        LeaseApplication app = reload(id);
        assertThat(app.status()).isEqualTo(ApplicationStatus.PROCESSING);
        assertThat(app.bureauAttempts()).isEqualTo(2);
    }

    @Test
    void claimForRetryRejectsApproved() {
        long id = insertNew();
        setStatus(id, ApplicationStatus.APPROVED);

        assertThat(repository.claimForRetry(id)).isZero();
        assertThat(reload(id).bureauAttempts()).isEqualTo(1);
    }

    @Test
    void claimForRetryRejectsFreshProcessing() {
        long id = insertNew();

        assertThat(repository.claimForRetry(id)).isZero();
        assertThat(reload(id).bureauAttempts()).isEqualTo(1);
    }

    @Test
    void claimForRetryClaimsProcessingOlderThan30Seconds() {
        long id = insertNew();
        jdbc.update("UPDATE lease_application SET updated_at = now() - interval '31 seconds' WHERE id = ?", id);

        assertThat(repository.claimForRetry(id)).isEqualTo(1);
        assertThat(reload(id).bureauAttempts()).isEqualTo(2);
    }

    @Test
    void claimForRetryUnknownIdReturnsZero() {
        assertThat(repository.claimForRetry(999_999L)).isZero();
    }

    // --- finalizeIfProcessing ---

    @Test
    void finalizeWritesOutcomeWhenProcessing() {
        long id = insertNew();

        int rows = repository.finalizeIfProcessing(id, "PENDING", null,
                "Pending: the credit bureau returned an error. Use Retry decision.", null);

        assertThat(rows).isEqualTo(1);
        LeaseApplication app = reload(id);
        assertThat(app.status()).isEqualTo(ApplicationStatus.PENDING);
        assertThat(app.creditScore()).isEmpty();
        assertThat(app.decidedAt()).isNull();
    }

    @Test
    void finalizeIgnoredWhenAlreadyDecided() {
        long id = insertNew();
        setStatus(id, ApplicationStatus.DECLINED);

        int rows = repository.finalizeIfProcessing(id, "APPROVED", 800, "late result", Instant.now());

        assertThat(rows).isZero();
        assertThat(reload(id).status()).isEqualTo(ApplicationStatus.DECLINED);
    }

    // --- list queries ---

    @Test
    void listIsNewestFirstAndFilterByStatus() {
        long oldest = insertNew();
        long middle = insertNew();
        long newest = insertNew();
        jdbc.update("UPDATE lease_application SET created_at = now() - interval '2 hours' WHERE id = ?", oldest);
        jdbc.update("UPDATE lease_application SET created_at = now() - interval '1 hour' WHERE id = ?", middle);
        setStatus(oldest, ApplicationStatus.APPROVED);
        setStatus(newest, ApplicationStatus.APPROVED);

        List<Long> all = repository.findAllByOrderByCreatedAtDescIdDesc().stream().map(LeaseApplication::id).toList();
        List<Long> approved = repository.findByStatusOrderByCreatedAtDescIdDesc(ApplicationStatus.APPROVED)
                .stream().map(LeaseApplication::id).toList();

        assertThat(all).containsExactly(newest, middle, oldest);
        assertThat(approved).containsExactly(newest, oldest);
    }

    // --- CHECK constraints ---

    @Test
    void amountBelowMinimumIsRejectedByDatabase() {
        assertThatThrownBy(() -> insert(UUID.randomUUID(), 499))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void scoreAboveMaximumIsRejectedByDatabase() {
        long id = insertNew();

        assertThatThrownBy(() -> repository.finalizeIfProcessing(id, "APPROVED", 900, "x", Instant.now()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
