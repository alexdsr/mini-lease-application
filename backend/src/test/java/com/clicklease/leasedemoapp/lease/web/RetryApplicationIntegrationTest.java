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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.PATH;
import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.body;
import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.submit;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Retry end to end against the real mock over HTTP (forced mode) and Postgres. Every test
 * asserts the bureau call-counter delta; the stale window is tested by moving updated_at back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RetryApplicationIntegrationTest extends PostgresContainerTest {

    /** Mock score 734: approved at any amount. */
    private static final String HIGH_SCORE_TAX_ID = "55-5555555";
    private static final String CONFLICT_MESSAGE =
            "This application can't be retried right now: it's either already decided or a retry is in progress.";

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
    void retryPendingWithSuccessDecides() throws Exception {
        long id = createPending(MockBureauMode.FAIL);
        mock.setMode(MockBureauMode.SUCCESS);
        long rowsBefore = rowCount();
        long before = counter.calls();

        ResponseEntity<String> response = retry(id);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode app = json(response);
        assertThat(app.get("id").asLong()).isEqualTo(id);
        assertThat(app.get("status").asText()).isEqualTo("APPROVED");
        assertThat(app.get("creditScore").asInt()).isEqualTo(734);
        assertThat(app.get("reason").asText())
                .isEqualTo("Approved: credit score 734 meets the 650 minimum for amounts up to $25,000.");
        assertThat(app.get("decidedAt").isNull()).isFalse();
        assertThat(app.get("bureauAttempts").asInt()).isEqualTo(2);
        assertThat(response.getBody()).doesNotContain(HIGH_SCORE_TAX_ID);
        assertThat(counter.calls()).isEqualTo(before + 1);
        assertThat(rowCount()).isEqualTo(rowsBefore);
    }

    @Test
    void retryPendingWithFailureStaysPendingWithRefreshedReasonAndTimestamp() throws Exception {
        long id = createPending(MockBureauMode.SLOW);
        Instant updatedBefore = Instant.parse(
                json(rest.getForEntity(PATH + "/" + id, String.class)).get("updatedAt").asText());
        mock.setMode(MockBureauMode.FAIL);
        long before = counter.calls();

        ResponseEntity<String> response = retry(id);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode app = json(response);
        assertThat(app.get("status").asText()).isEqualTo("PENDING");
        assertThat(app.get("creditScore").isNull()).isTrue();
        assertThat(app.get("decidedAt").isNull()).isTrue();
        // Was the timeout reason from the submit; now the error reason from the retry.
        assertThat(app.get("reason").asText())
                .isEqualTo("Pending: the credit bureau returned an error. Use Retry decision.");
        assertThat(Instant.parse(app.get("updatedAt").asText())).isAfter(updatedBefore);
        assertThat(app.get("bureauAttempts").asInt()).isEqualTo(2);
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void retryDecidedApplicationIs409WithoutCall() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        long id = create();
        long before = counter.calls();

        ResponseEntity<String> response = retry(id);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json(response).get("errors").get(0).get("message").asText()).isEqualTo(CONFLICT_MESSAGE);
        assertThat(attempts(id)).isEqualTo(1);
        assertThat(counter.calls()).isEqualTo(before);
    }

    @Test
    void retryFreshProcessingIs409WithoutCall() throws Exception {
        long id = createPending(MockBureauMode.FAIL);
        jdbc.update("UPDATE lease_application SET status = 'PROCESSING', updated_at = now() WHERE id = ?", id);
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();

        ResponseEntity<String> response = retry(id);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(counter.calls()).isEqualTo(before);
    }

    @Test
    void retryStaleProcessingIsClaimed() throws Exception {
        long id = createPending(MockBureauMode.FAIL);
        // Simulates a crash mid-call 31 s ago, without waiting.
        jdbc.update("UPDATE lease_application SET status = 'PROCESSING', "
                + "updated_at = now() - interval '31 seconds' WHERE id = ?", id);
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();

        ResponseEntity<String> response = retry(id);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json(response).get("status").asText()).isEqualTo("APPROVED");
        assertThat(json(response).get("bureauAttempts").asInt()).isEqualTo(2);
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void retryUnknownIdIs404WithoutCall() throws Exception {
        long before = counter.calls();

        ResponseEntity<String> response = retry(999_999_999L);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(counter.calls()).isEqualTo(before);
    }

    @Test
    void twoConcurrentRetriesCallBureauOnce() throws Exception {
        long id = createPending(MockBureauMode.FAIL);
        mock.setMode(MockBureauMode.SUCCESS);
        long rowsBefore = rowCount();
        long before = counter.calls();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<ResponseEntity<String>>> futures = List.of(
                    pool.submit(() -> {
                        start.await();
                        return retry(id);
                    }),
                    pool.submit(() -> {
                        start.await();
                        return retry(id);
                    }));
            start.countDown();
            ResponseEntity<String> a = futures.get(0).get(10, TimeUnit.SECONDS);
            ResponseEntity<String> b = futures.get(1).get(10, TimeUnit.SECONDS);

            assertThat(List.of(a.getStatusCode().value(), b.getStatusCode().value()))
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(attempts(id)).isEqualTo(2);
            assertThat(rowCount()).isEqualTo(rowsBefore);
            assertThat(counter.calls()).isEqualTo(before + 1);
        } finally {
            pool.shutdownNow();
        }
    }

    private long createPending(MockBureauMode mode) throws Exception {
        mock.setMode(mode);
        long id = create();
        assertThat(json(rest.getForEntity(PATH + "/" + id, String.class)).get("status").asText())
                .isEqualTo("PENDING");
        return id;
    }

    private long create() throws Exception {
        ResponseEntity<String> response = submit(rest, UUID.randomUUID().toString(), body(HIGH_SCORE_TAX_ID, 10_000));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return json(response).get("id").asLong();
    }

    private ResponseEntity<String> retry(long id) {
        return rest.postForEntity(PATH + "/" + id + "/retry", null, String.class);
    }

    private int attempts(long id) {
        return jdbc.queryForObject("SELECT bureau_attempts FROM lease_application WHERE id = ?", Integer.class, id);
    }

    private long rowCount() {
        return jdbc.queryForObject("SELECT count(*) FROM lease_application", Long.class);
    }

    private JsonNode json(ResponseEntity<String> response) throws Exception {
        return mapper.readTree(response.getBody());
    }
}
