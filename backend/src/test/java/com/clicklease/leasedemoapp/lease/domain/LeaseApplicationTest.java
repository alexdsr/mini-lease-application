package com.clicklease.leasedemoapp.lease.domain;

import com.clicklease.leasedemoapp.PostgresContainerTest;
import com.clicklease.leasedemoapp.lease.persistence.LeaseApplicationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The read-only entity maps every column and exposes value objects; toString() is masked. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class LeaseApplicationTest extends PostgresContainerTest {

    private static final String TAX_ID = "12-3456789";

    @Autowired
    private LeaseApplicationRepository repository;

    private LeaseApplication insert() {
        UUID key = UUID.randomUUID();
        long id = repository.insertIfAbsent(key, "Acme LLC", "Jane Doe", "jane@acme.test",
                TAX_ID, "Espresso machine", 12_000).orElseThrow();
        return repository.findById(id).orElseThrow();
    }

    @Test
    void newRowIsProcessingWithOneAttemptAndValueObjects() {
        LeaseApplication app = insert();

        assertThat(app.status()).isEqualTo(ApplicationStatus.PROCESSING);
        assertThat(app.bureauAttempts()).isEqualTo(1);
        assertThat(app.taxId()).isEqualTo(new TaxId(TAX_ID));
        assertThat(app.amount()).isEqualTo(new LeaseAmount(12_000));
        assertThat(app.creditScore()).isEmpty();
        assertThat(app.decisionReason()).isNull();
        assertThat(app.decidedAt()).isNull();
        assertThat(app.createdAt()).isNotNull();
        assertThat(app.updatedAt()).isNotNull();
        assertThat(app.businessName()).isEqualTo("Acme LLC");
        assertThat(app.ownerFullName()).isEqualTo("Jane Doe");
        assertThat(app.email()).isEqualTo("jane@acme.test");
        assertThat(app.equipmentDescription()).isEqualTo("Espresso machine");
    }

    @Test
    void decidedRowExposesCreditScore() {
        LeaseApplication app = insert();
        Decision decision = DecisionPolicy.decide(new CreditScore(700), app.amount());
        repository.finalizeIfProcessing(app.id(), decision.status().name(),
                decision.score().value(), decision.reason(), java.time.Instant.now());

        LeaseApplication decided = repository.findById(app.id()).orElseThrow();

        assertThat(decided.status()).isEqualTo(ApplicationStatus.APPROVED);
        assertThat(decided.creditScore()).contains(new CreditScore(700));
        assertThat(decided.decisionReason()).isEqualTo(decision.reason());
        assertThat(decided.decidedAt()).isNotNull();
    }

    @Test
    void toStringIsMasked() {
        String text = insert().toString();

        assertThat(text).doesNotContain(TAX_ID).doesNotContain("3456789").contains("**-***6789");
    }
}
