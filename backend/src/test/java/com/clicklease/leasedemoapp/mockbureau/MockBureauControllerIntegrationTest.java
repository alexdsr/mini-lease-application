package com.clicklease.leasedemoapp.mockbureau;

import com.clicklease.leasedemoapp.PostgresContainerTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** The mock vendor's HTTP endpoints, called over real HTTP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MockBureauControllerIntegrationTest extends PostgresContainerTest {

    @LocalServerPort
    private int port;

    @Autowired
    private MockCreditBureau bureau;

    @Autowired
    private CallCounter counter;

    private RestClient http;

    @BeforeEach
    void setUp() {
        http = RestClient.builder()
                .baseUrl("http://localhost:" + port + "/mock-bureau")
                .defaultStatusHandler(status -> true, (request, response) -> { })
                .build();
    }

    @AfterEach
    void resetMode() {
        bureau.setMode(MockBureauMode.RANDOM);
    }

    @Test
    void successModeReturnsDeterministicScoreAndCountsTheCall() {
        bureau.setMode(MockBureauMode.SUCCESS);
        long before = counter.calls();

        ResponseEntity<String> response = postScore("{\"taxId\":\"12-3456789\"}");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo("{\"score\":466}");
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void failModeReturns500AndStillCountsTheCall() {
        bureau.setMode(MockBureauMode.FAIL);
        long before = counter.calls();

        ResponseEntity<String> response = postScore("{\"taxId\":\"12-3456789\"}");

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(counter.calls()).isEqualTo(before + 1);
    }

    @Test
    void invalidTaxIdReturns400WithoutEchoingIt() {
        bureau.setMode(MockBureauMode.SUCCESS);

        ResponseEntity<String> response = postScore("{\"taxId\":\"987654321\"}");

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).doesNotContain("987654321");
    }

    @Test
    void statsReportCallsAndCost() {
        bureau.setMode(MockBureauMode.FAIL);
        postScore("{\"taxId\":\"12-3456789\"}");

        ResponseEntity<MockBureauController.StatsResponse> response =
                http.get().uri("/stats").retrieve().toEntity(MockBureauController.StatsResponse.class);

        long calls = counter.calls();
        assertThat(response.getBody().calls()).isEqualTo(calls);
        assertThat(response.getBody().costUsd()).isEqualByComparingTo(counter.costUsd());
        assertThat(counter.costUsd()).isEqualByComparingTo(String.valueOf(calls * 1.5));
    }

    @Test
    void modeEndpointSwitchesMode() {
        ResponseEntity<Void> response = http.put().uri("/mode")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"mode\":\"SLOW\"}")
                .retrieve().toBodilessEntity();

        assertThat(response.getStatusCode().value()).isEqualTo(204);
        assertThat(bureau.mode()).isEqualTo(MockBureauMode.SLOW);
    }

    private ResponseEntity<String> postScore(String json) {
        return http.post().uri("/credit-score")
                .contentType(MediaType.APPLICATION_JSON)
                .body(json)
                .retrieve().toEntity(String.class);
    }
}
