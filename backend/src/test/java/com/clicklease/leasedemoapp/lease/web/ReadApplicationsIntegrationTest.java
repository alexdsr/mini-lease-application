package com.clicklease.leasedemoapp.lease.web;

import com.clicklease.leasedemoapp.PostgresContainerTest;
import com.clicklease.leasedemoapp.mockbureau.CallCounter;
import com.clicklease.leasedemoapp.mockbureau.MockBureauMode;
import com.clicklease.leasedemoapp.mockbureau.MockCreditBureau;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.PATH;
import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.body;
import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.submit;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * List, filter and detail over HTTP against Postgres. The database is shared with other test
 * classes, so assertions look at this test's own rows and at ordering across the whole list.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReadApplicationsIntegrationTest extends PostgresContainerTest {

    /** Mock scores: 55-5555555 → 734, 12-3456789 → 466. */
    private static final String HIGH_SCORE_TAX_ID = "55-5555555";
    private static final String LOW_SCORE_TAX_ID = "12-3456789";
    /** Any full Tax ID (XX-XXXXXXX) in a response body is a leak. */
    private static final String FULL_TAX_ID = ".*\\d{2}-\\d{7}.*";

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

    @AfterEach
    void resetMode() {
        mock.setMode(MockBureauMode.RANDOM);
    }

    @Test
    void listIsNewestFirstAndMasked() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        long first = create(HIGH_SCORE_TAX_ID);
        long second = create(LOW_SCORE_TAX_ID);
        long third = create(HIGH_SCORE_TAX_ID);
        long before = counter.calls();

        ResponseEntity<String> response = rest.getForEntity(PATH, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode items = json(response);
        List<Long> ids = new ArrayList<>();
        List<Instant> created = new ArrayList<>();
        items.forEach(item -> {
            ids.add(item.get("id").asLong());
            created.add(Instant.parse(item.get("createdAt").asText()));
        });
        assertThat(ids).containsSubsequence(third, second, first);
        for (int i = 1; i < created.size(); i++) {
            assertThat(created.get(i)).isBeforeOrEqualTo(created.get(i - 1));
        }
        JsonNode item = items.get(ids.indexOf(third));
        assertThat(fieldNames(item)).containsExactlyInAnyOrder(
                "id", "businessName", "amountUsd", "status", "createdAt", "taxIdMasked");
        assertThat(item.get("taxIdMasked").asText()).isEqualTo("**-***5555");
        assertThat(response.getBody()).doesNotMatch(FULL_TAX_ID);
        assertThat(counter.calls()).isEqualTo(before);
    }

    @Test
    void filterReturnsOnlyTheRequestedStatus() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        long approved = create(HIGH_SCORE_TAX_ID);
        long declined = create(LOW_SCORE_TAX_ID);
        mock.setMode(MockBureauMode.FAIL);
        long pending = create(HIGH_SCORE_TAX_ID);
        long processing = create(HIGH_SCORE_TAX_ID);
        jdbc.update("UPDATE lease_application SET status = 'PROCESSING' WHERE id = ?", processing);

        assertFilter("APPROVED", approved, declined, pending, processing);
        assertFilter("DECLINED", declined, approved, pending, processing);
        assertFilter("PENDING", pending, approved, declined, processing);
        assertFilter("PROCESSING", processing, approved, declined, pending);
    }

    @Test
    void unknownStatusIs400WithoutEchoingTheValue() throws Exception {
        ResponseEntity<String> response = rest.getForEntity(PATH + "?status=approvedish", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode error = json(response).get("errors").get(0);
        assertThat(error.get("field").asText()).isEqualTo("status");
        assertThat(error.get("message").asText())
                .isEqualTo("Must be one of APPROVED, DECLINED, PENDING, PROCESSING");
        assertThat(response.getBody()).doesNotContain("approvedish");
    }

    @Test
    void detailReturnsAllFieldsMasked() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        long id = create(HIGH_SCORE_TAX_ID);
        long before = counter.calls();

        ResponseEntity<String> response = rest.getForEntity(PATH + "/" + id, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode app = json(response);
        assertThat(app.get("id").asLong()).isEqualTo(id);
        assertThat(app.get("status").asText()).isEqualTo("APPROVED");
        assertThat(app.get("creditScore").asInt()).isEqualTo(734);
        assertThat(app.get("taxIdMasked").asText()).isEqualTo("**-***5555");
        assertThat(app.get("businessName").asText()).isEqualTo("Acme LLC");
        assertThat(app.get("bureauAttempts").asInt()).isEqualTo(1);
        assertThat(response.getBody()).doesNotMatch(FULL_TAX_ID);
        assertThat(counter.calls()).isEqualTo(before);
    }

    @Test
    void unknownIdIs404() throws Exception {
        ResponseEntity<String> response = rest.getForEntity(PATH + "/999999999", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json(response).get("errors").get(0).get("message").asText()).isEqualTo("Application not found");
    }

    @Test
    void nonNumericIdIs400() throws Exception {
        ResponseEntity<String> response = rest.getForEntity(PATH + "/abc", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(json(response).get("errors").get(0).get("field").asText()).isEqualTo("id");
    }

    private void assertFilter(String status, long expected, long... excluded) throws Exception {
        ResponseEntity<String> response = rest.getForEntity(PATH + "?status=" + status, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : json(response)) {
            assertThat(item.get("status").asText()).isEqualTo(status);
            ids.add(item.get("id").asLong());
        }
        assertThat(ids).contains(expected);
        for (long other : excluded) {
            assertThat(ids).doesNotContain(other);
        }
        assertThat(response.getBody()).doesNotMatch(FULL_TAX_ID);
    }

    private long create(String taxId) throws Exception {
        ResponseEntity<String> response = submit(rest, UUID.randomUUID().toString(), body(taxId, 10_000));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return json(response).get("id").asLong();
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private JsonNode json(ResponseEntity<String> response) throws Exception {
        return mapper.readTree(response.getBody());
    }
}
