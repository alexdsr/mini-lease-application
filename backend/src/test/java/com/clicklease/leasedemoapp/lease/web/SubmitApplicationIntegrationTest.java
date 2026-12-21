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

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.body;
import static com.clicklease.leasedemoapp.lease.web.ApplicationRequests.submit;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Submit end to end: HTTP → service → real mock bureau over HTTP (forced mode) → Postgres.
 * Every test sets its mode, asserts the call-counter delta, and the mode is reset afterwards.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SubmitApplicationIntegrationTest extends PostgresContainerTest {

    /** Mock scores: 55-5555555 → 734, 12-3456789 → 466. */
    private static final String HIGH_SCORE_TAX_ID = "55-5555555";
    private static final String LOW_SCORE_TAX_ID = "12-3456789";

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
    void successApprovesWithScoreReasonAndOneCall() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();

        ResponseEntity<String> response = submit(rest, newKey(), body(HIGH_SCORE_TAX_ID, 30_000));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode app = json(response);
        assertThat(app.get("status").asText()).isEqualTo("APPROVED");
        assertThat(app.get("creditScore").asInt()).isEqualTo(734);
        assertThat(app.get("reason").asText())
                .isEqualTo("Approved: credit score 734 meets the 700 minimum for amounts over $25,000.");
        assertThat(app.get("decidedAt").isNull()).isFalse();
        assertThat(app.get("bureauAttempts").asInt()).isEqualTo(1);
        assertThat(app.get("taxIdMasked").asText()).isEqualTo("**-***5555");
        assertThat(response.getBody()).doesNotContain(HIGH_SCORE_TAX_ID);
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void successDeclinesLowScore() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();

        ResponseEntity<String> response = submit(rest, newKey(), body(LOW_SCORE_TAX_ID, 10_000));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode app = json(response);
        assertThat(app.get("status").asText()).isEqualTo("DECLINED");
        assertThat(app.get("creditScore").asInt()).isEqualTo(466);
        assertThat(app.get("reason").asText())
                .isEqualTo("Declined: credit score 466 is below the 650 minimum for amounts up to $25,000.");
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void bureauErrorLeavesApplicationPending() throws Exception {
        mock.setMode(MockBureauMode.FAIL);
        long before = counter.calls();

        ResponseEntity<String> response = submit(rest, newKey(), body(HIGH_SCORE_TAX_ID, 10_000));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode app = json(response);
        assertThat(app.get("status").asText()).isEqualTo("PENDING");
        assertThat(app.get("creditScore").isNull()).isTrue();
        assertThat(app.get("decidedAt").isNull()).isTrue();
        assertThat(app.get("reason").asText())
                .isEqualTo("Pending: the credit bureau returned an error. Use Retry decision.");
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void slowBureauLeavesApplicationPendingWithinDeadline() throws Exception {
        mock.setMode(MockBureauMode.SLOW);
        long before = counter.calls();

        long start = System.nanoTime();
        ResponseEntity<String> response = submit(rest, newKey(), body(HIGH_SCORE_TAX_ID, 10_000));
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode app = json(response);
        assertThat(app.get("status").asText()).isEqualTo("PENDING");
        assertThat(app.get("decidedAt").isNull()).isTrue();
        assertThat(app.get("reason").asText())
                .isEqualTo("Pending: the credit bureau did not respond within 2 seconds. Use Retry decision.");
        assertThat(elapsedMs).isLessThan(2_500);
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void sameKeyTwiceReturnsOriginalWithoutSecondCall() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();
        String key = newKey();

        ResponseEntity<String> first = submit(rest, key, body(HIGH_SCORE_TAX_ID, 10_000));
        // Different body, same key: the original application is returned (D8).
        ResponseEntity<String> second = submit(rest, key, body(HIGH_SCORE_TAX_ID, 20_000));

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json(second).get("id").asLong()).isEqualTo(json(first).get("id").asLong());
        assertThat(json(second).get("amountUsd").asInt()).isEqualTo(10_000);
        assertThat(rowsWithKey(key)).isEqualTo(1);
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void sameKeyFromTwoConcurrentRequestsCallsBureauOnce() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();
        String key = newKey();
        String json = body(HIGH_SCORE_TAX_ID, 10_000);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<ResponseEntity<String>>> futures = List.of(
                    pool.submit(() -> {
                        start.await();
                        return submit(rest, key, json);
                    }),
                    pool.submit(() -> {
                        start.await();
                        return submit(rest, key, json);
                    }));
            start.countDown();
            ResponseEntity<String> a = futures.get(0).get(10, TimeUnit.SECONDS);
            ResponseEntity<String> b = futures.get(1).get(10, TimeUnit.SECONDS);

            assertThat(List.of(a.getStatusCode().value(), b.getStatusCode().value()))
                    .containsExactlyInAnyOrder(201, 200);
            ResponseEntity<String> replay = a.getStatusCode().value() == 200 ? a : b;
            ResponseEntity<String> created = replay == a ? b : a;
            assertThat(json(replay).get("id").asLong()).isEqualTo(json(created).get("id").asLong());
            // The replay may arrive while the winner is still waiting on the bureau.
            assertThat(json(replay).get("status").asText()).isIn("PROCESSING", "APPROVED");
            assertThat(json(created).get("status").asText()).isEqualTo("APPROVED");
            assertThat(rowsWithKey(key)).isEqualTo(1);
            assertThat(counter.calls()).isEqualTo(before + 1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void byKeyReturnsStoredApplicationWithoutCallingBureau() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        String key = newKey();
        ResponseEntity<String> created = submit(rest, key, body(HIGH_SCORE_TAX_ID, 10_000));
        long before = counter.calls();

        ResponseEntity<String> found = rest.getForEntity(ApplicationRequests.PATH + "/by-key/" + key, String.class);

        assertThat(found.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json(found).get("id").asLong()).isEqualTo(json(created).get("id").asLong());
        assertThat(found.getBody()).doesNotContain(HIGH_SCORE_TAX_ID);
        assertThat(counter.calls()).isEqualTo(before);
    }

    @Test
    void byKeyUnknownIs404() throws Exception {
        mock.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();

        ResponseEntity<String> response = rest.getForEntity(ApplicationRequests.PATH + "/by-key/" + newKey(), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json(response).get("errors").get(0).get("message").asText()).isEqualTo("Application not found");
        assertThat(counter.calls()).isEqualTo(before);
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    private int rowsWithKey(String key) {
        return jdbc.queryForObject("SELECT count(*) FROM lease_application WHERE idempotency_key = ?::uuid",
                Integer.class, key);
    }

    private JsonNode json(ResponseEntity<String> response) throws Exception {
        return mapper.readTree(response.getBody());
    }
}
