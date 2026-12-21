package com.clicklease.leasedemoapp.lease.bureau;

import com.clicklease.leasedemoapp.lease.domain.BureauFailure;
import com.clicklease.leasedemoapp.lease.domain.CreditScore;
import com.clicklease.leasedemoapp.lease.domain.TaxId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Failure translation and executor behaviour, against a stub vendor. No Spring context. */
class HttpCreditBureauClientTest {

    private static final TaxId TAX_ID = new TaxId("12-3456789");

    private final StubBureauServer stub;

    HttpCreditBureauClientTest() throws IOException {
        stub = new StubBureauServer();
    }

    @AfterEach
    void stopStub() {
        stub.close();
    }

    private static HttpCreditBureauClient client(String baseUrl, Duration timeout, ExecutorService executor) {
        return new HttpCreditBureauClient(
                new BureauProperties(baseUrl, timeout, Duration.ofMillis(500)), executor);
    }

    private HttpCreditBureauClient client() {
        return client(stub.baseUrl(), Duration.ofSeconds(2), Executors.newSingleThreadExecutor());
    }

    @Test
    void validScoreIsSuccess() {
        stub.respond(200, "application/json", "{\"score\":700}");

        assertThat(client().check(TAX_ID)).isEqualTo(new CreditCheckResult.Success(new CreditScore(700)));
        assertThat(stub.calls()).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0} {1} [{2}] -> Unavailable(ERROR)")
    @CsvSource(delimiter = '|', value = {
            "200 | application/json | not json",
            "200 | application/json | {}",
            "200 | application/json | {\"score\":null}",
            "200 | application/json | {\"score\":\"high\"}",
            "200 | application/json | {\"score\":299}",
            "200 | application/json | {\"score\":851}",
            "200 | text/html        | <html>ok</html>",
            "503 | application/json | {\"error\":\"down\"}",
            "404 | application/json | {}"
    })
    void badAnswersAreUnavailableWithError(int status, String contentType, String body) {
        stub.respond(status, contentType, body);

        assertThat(client().check(TAX_ID))
                .isEqualTo(new CreditCheckResult.Unavailable(BureauFailure.ERROR));
        assertThat(stub.calls()).isEqualTo(1);
    }

    @Test
    void connectionRefusedIsUnavailableWithError() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        CreditCheckResult result = client("http://localhost:" + closedPort, Duration.ofSeconds(2),
                Executors.newSingleThreadExecutor()).check(TAX_ID);

        assertThat(result).isEqualTo(new CreditCheckResult.Unavailable(BureauFailure.ERROR));
    }

    @Test
    void rejectedTaskIsUnavailableWithErrorAndNoCall() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.shutdown();

        CreditCheckResult result = client(stub.baseUrl(), Duration.ofSeconds(2), executor).check(TAX_ID);

        assertThat(result).isEqualTo(new CreditCheckResult.Unavailable(BureauFailure.ERROR));
        assertThat(stub.calls()).isZero();
    }

    @Test
    void deadlineCancelsTheWorkerInsteadOfLettingItWait() throws InterruptedException {
        stub.hang();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(1));
        // Short deadline; the read-timeout backstop is 1 s later, so only cancel(true) can free the worker in time.
        HttpCreditBureauClient client = client(stub.baseUrl(), Duration.ofMillis(300), executor);

        CreditCheckResult result = client.check(TAX_ID);

        assertThat(result).isEqualTo(new CreditCheckResult.Unavailable(BureauFailure.TIMEOUT));
        assertThat(stub.calls()).isEqualTo(1);
        long freeBy = System.nanoTime() + Duration.ofMillis(500).toNanos();
        while (executor.getActiveCount() > 0 && System.nanoTime() < freeBy) {
            Thread.sleep(10);
        }
        assertThat(executor.getActiveCount()).isZero();
    }

    @Test
    void destroyShutsDownTheExecutor() {
        ExecutorService executor = Executors.newSingleThreadExecutor();

        client(stub.baseUrl(), Duration.ofSeconds(2), executor).destroy();

        assertThat(executor.isShutdown()).isTrue();
    }
}
