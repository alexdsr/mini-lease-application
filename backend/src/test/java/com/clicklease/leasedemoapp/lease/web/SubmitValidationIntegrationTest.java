package com.clicklease.leasedemoapp.lease.web;

import com.clicklease.leasedemoapp.PostgresContainerTest;
import com.clicklease.leasedemoapp.mockbureau.CallCounter;
import com.clicklease.leasedemoapp.mockbureau.MockBureauMode;
import com.clicklease.leasedemoapp.mockbureau.MockCreditBureau;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.body;
import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.submit;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Rejected submissions: 400 with {@code { errors: [ { field, message } ] }}, no rejected value in
 * the body, no row stored and no bureau call. Mode SUCCESS is set so a stray call would be counted.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SubmitValidationIntegrationTest extends PostgresContainerTest {

    private static final String VALID_TAX_ID = "55-5555555";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private MockCreditBureau mock;

    @Autowired
    private CallCounter counter;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    private long callsBefore;
    private String key;

    @BeforeEach
    void setUp() {
        mock.setMode(MockBureauMode.SUCCESS);
        callsBefore = counter.calls();
        key = UUID.randomUUID().toString();
    }

    @AfterEach
    void resetMode() {
        mock.setMode(MockBureauMode.RANDOM);
    }

    @Test
    void invalidTaxIdIsRejectedWithoutEchoingIt() throws Exception {
        String badTaxId = "123-456789";

        ResponseEntity<String> response = submit(rest, key, body(badTaxId, 10_000));

        assertRejected(response, "taxId", "Use the format XX-XXXXXXX");
        assertThat(response.getBody()).doesNotContain(badTaxId);
    }

    @Test
    void decimalAmountIsRejectedNotRounded() throws Exception {
        ResponseEntity<String> response = submit(rest, key, body(VALID_TAX_ID, "1200.50"));

        assertRejected(response, "amountUsd", "Enter a whole dollar amount");
        assertThat(response.getBody()).doesNotContain(VALID_TAX_ID);
    }

    @Test
    void decimalAmountWithZeroCentsIsAlsoRejected() throws Exception {
        ResponseEntity<String> response = submit(rest, key, body(VALID_TAX_ID, "1200.0"));

        assertRejected(response, "amountUsd", "Enter a whole dollar amount");
    }

    @ParameterizedTest
    @ValueSource(ints = {499, 50_001})
    void amountOutsideRangeIsRejected(int amount) throws Exception {
        ResponseEntity<String> response = submit(rest, key, body(VALID_TAX_ID, amount));

        assertRejected(response, "amountUsd", "Amount must be between $500 and $50,000");
    }

    @Test
    void emptyBodyReportsEveryRequiredField() throws Exception {
        ResponseEntity<String> response = submit(rest, key, "{}");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        List<String> fields = new ArrayList<>();
        json(response).get("errors").forEach(e -> fields.add(e.get("field").asText()));
        assertThat(fields).containsExactly(
                "amountUsd", "businessName", "email", "equipmentDescription", "ownerFullName", "taxId");
        assertNothingStoredOrCalled();
    }

    @Test
    void invalidEmailIsRejected() throws Exception {
        String json = body(VALID_TAX_ID, 10_000).replace("jane@acme.test", "not-an-email");

        ResponseEntity<String> response = submit(rest, key, json);

        assertRejected(response, "email", "Enter a valid email address");
    }

    @Test
    void missingIdempotencyKeyIsRejected() throws Exception {
        ResponseEntity<String> response = submit(rest, null, body(VALID_TAX_ID, 10_000));

        assertRejected(response, "Idempotency-Key", "Idempotency-Key header is required");
    }

    @Test
    void nonUuidIdempotencyKeyIsRejected() throws Exception {
        key = "not-a-uuid";

        ResponseEntity<String> response = submit(rest, key, body(VALID_TAX_ID, 10_000));

        assertRejected(response, "Idempotency-Key", "Must be a valid UUID");
    }

    @Test
    void malformedJsonGetsGenericMessage() throws Exception {
        String malformed = "{\"taxId\": \"" + VALID_TAX_ID + "\", \"amountUsd\": }";

        ResponseEntity<String> response = submit(rest, key, malformed);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode error = json(response).get("errors").get(0);
        assertThat(error.get("field").isNull()).isTrue();
        assertThat(error.get("message").asText()).isEqualTo(GlobalExceptionHandler.MALFORMED_BODY);
        assertThat(response.getBody()).doesNotContain(VALID_TAX_ID);
        assertNothingStoredOrCalled();
    }

    @Test
    void byKeyWithNonUuidIsRejected() throws Exception {
        ResponseEntity<String> response = rest.getForEntity(ApplicationRequests.PATH + "/by-key/nope", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(json(response).get("errors").get(0).get("field").asText()).isEqualTo("key");
    }

    private void assertRejected(ResponseEntity<String> response, String field, String message) throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode errors = json(response).get("errors");
        assertThat(errors.size()).isEqualTo(1);
        assertThat(errors.get(0).get("field").asText()).isEqualTo(field);
        assertThat(errors.get(0).get("message").asText()).isEqualTo(message);
        assertNothingStoredOrCalled();
    }

    private void assertNothingStoredOrCalled() {
        Integer rows = jdbc.queryForObject(
                "SELECT count(*) FROM lease_application WHERE idempotency_key::text = ?", Integer.class, key);
        assertThat(rows).isZero();
        assertThat(counter.calls()).isEqualTo(callsBefore);
    }

    private JsonNode json(ResponseEntity<String> response) throws Exception {
        return mapper.readTree(response.getBody());
    }
}
