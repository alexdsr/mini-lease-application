package com.clicklease.leasedemoapp.lease.web;

import com.clicklease.leasedemoapp.PostgresContainerTest;
import com.clicklease.leasedemoapp.lease.persistence.LeaseApplicationRepository;
import com.clicklease.leasedemoapp.mockbureau.CallCounter;
import com.clicklease.leasedemoapp.mockbureau.MockBureauMode;
import com.clicklease.leasedemoapp.mockbureau.MockCreditBureau;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.UUID;

import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.body;
import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.submit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * The full Tax ID never reaches the logs (or the response) on the paths most likely to leak it:
 * validation errors, bureau failures, malformed JSON, coercion errors and DB constraint errors.
 * Where possible a positive assertion proves the log line was really captured.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class TaxIdLoggingIntegrationTest extends PostgresContainerTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private MockCreditBureau mock;

    @Autowired
    private CallCounter counter;

    @Autowired
    private LeaseApplicationRepository repository;

    @AfterEach
    void resetMode() {
        mock.setMode(MockBureauMode.RANDOM);
    }

    @Test
    void invalidTaxIdIsNotLogged(CapturedOutput output) {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();
        String badTaxId = "98-76543210";

        ResponseEntity<String> response = submit(rest, newKey(), body(badTaxId, 10_000));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).doesNotContain(badTaxId);
        assertThat(output.getAll()).doesNotContain(badTaxId);
        assertThat(counter.calls()).isEqualTo(before);
    }

    @Test
    void bureauFailureLogsOnlyMaskedTaxId(CapturedOutput output) {
        mock.setMode(MockBureauMode.FAIL);
        long before = counter.calls();
        String taxId = "98-7654321";

        ResponseEntity<String> response = submit(rest, newKey(), body(taxId, 10_000));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).doesNotContain(taxId);
        assertThat(output.getAll()).doesNotContain(taxId).contains("**-***4321");
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void malformedJsonWithTaxIdIsNotLogged(CapturedOutput output) {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();
        String taxId = "97-6543210";
        String malformed = "{\"taxId\": \"" + taxId + "\", \"amountUsd\": 12-3456789x }";

        ResponseEntity<String> response = submit(rest, newKey(), malformed);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).doesNotContain(taxId).doesNotContain("12-3456789");
        assertThat(output.getAll()).doesNotContain(taxId).doesNotContain("12-3456789");
        assertThat(counter.calls()).isEqualTo(before);
    }

    @Test
    void decimalAmountWithValidTaxIdIsNotLogged(CapturedOutput output) {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();
        String taxId = "96-5432109";

        ResponseEntity<String> response = submit(rest, newKey(), body(taxId, "1200.50"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).doesNotContain(taxId);
        assertThat(output.getAll()).doesNotContain(taxId);
        assertThat(counter.calls()).isEqualTo(before);
    }

    @Test
    void constraintViolationDoesNotLeakTaxId(CapturedOutput output) {
        String taxId = "95-4321098";

        // Bypasses API validation on purpose: amount 499 breaks the CHECK constraint.
        DataIntegrityViolationException ex = catchThrowableOfType(DataIntegrityViolationException.class,
                () -> repository.insertIfAbsent(UUID.randomUUID(), "Acme LLC", "Jane Doe", "jane@acme.test",
                        taxId, "Espresso machine", 499));

        assertThat(ex).isNotNull();
        assertThat(ex.getMessage()).doesNotContain(taxId);
        // Hibernate logs the SQL error; prove it was captured, then that it is clean.
        assertThat(output.getAll()).contains("violates check constraint").doesNotContain(taxId);
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }
}
