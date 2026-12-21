package com.clicklease.leasedemoapp.lease.bureau;

import com.clicklease.leasedemoapp.lease.domain.BureauFailure;
import com.clicklease.leasedemoapp.lease.domain.CreditScore;
import com.clicklease.leasedemoapp.lease.domain.InvalidDomainValueException;
import com.clicklease.leasedemoapp.lease.domain.TaxId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Anti-corruption layer for the credit bureau over HTTP.
 *
 * <p>A read timeout alone does not cap total time (a slow server can drip bytes), so each call
 * runs on a small bounded pool and the caller waits at most {@code bureau.timeout}. On the
 * deadline the call is cancelled and its late answer is ignored. Every failure becomes
 * {@link CreditCheckResult.Unavailable}; nothing is thrown and nothing is retried (each call costs
 * $1.50). Logs show only the masked Tax ID.
 */
@Component
public class HttpCreditBureauClient
        implements CreditBureauClient, ApplicationListener<WebServerInitializedEvent>, DisposableBean {

    static final String SCORE_PATH = "/mock-bureau/credit-score";
    private static final int POOL_SIZE = 4;
    private static final int QUEUE_CAPACITY = 16;
    /** Backstop only: frees a worker even if it ignores interruption. The deadline fires first. */
    private static final Duration READ_TIMEOUT_MARGIN = Duration.ofSeconds(1);

    private static final Logger log = LoggerFactory.getLogger(HttpCreditBureauClient.class);

    private final Duration timeout;
    private final JdkClientHttpRequestFactory requestFactory;
    private final ExecutorService executor;
    /** Null until the base URL is known: configured, or the embedded server's actual port. */
    private volatile RestClient restClient;

    @Autowired
    public HttpCreditBureauClient(BureauProperties properties) {
        this(properties, newBoundedExecutor());
    }

    HttpCreditBureauClient(BureauProperties properties, ExecutorService executor) {
        this.timeout = properties.timeout();
        this.executor = executor;
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.connectTimeout())
                .build();
        this.requestFactory = new JdkClientHttpRequestFactory(httpClient);
        this.requestFactory.setReadTimeout(properties.timeout().plus(READ_TIMEOUT_MARGIN));
        if (StringUtils.hasText(properties.baseUrl())) {
            this.restClient = buildRestClient(properties.baseUrl());
        }
    }

    /** With no configured URL, call this app's own mock on the port the server really bound. */
    @Override
    public void onApplicationEvent(WebServerInitializedEvent event) {
        if (restClient == null && event.getApplicationContext().getServerNamespace() == null) {
            restClient = buildRestClient("http://localhost:" + event.getWebServer().getPort());
        }
    }

    @Override
    public CreditCheckResult check(TaxId taxId) {
        RestClient client = restClient;
        if (client == null) {
            log.warn("Credit bureau URL is not known yet; check for {} not sent", taxId);
            return unavailable(BureauFailure.ERROR);
        }
        Future<CreditCheckResult> future;
        try {
            future = executor.submit(() -> call(client, taxId));
        } catch (RejectedExecutionException e) {
            log.warn("Credit bureau check for {} rejected: adapter busy or shut down", taxId);
            return unavailable(BureauFailure.ERROR);
        }
        try {
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            log.warn("Credit bureau did not answer within {} ms for {}", timeout.toMillis(), taxId);
            return unavailable(BureauFailure.TIMEOUT);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            return unavailable(BureauFailure.ERROR);
        } catch (ExecutionException e) {
            // call() catches every Exception, so only an Error can land here.
            log.warn("Credit bureau check for {} failed: {}", taxId, e.getCause().getClass().getSimpleName());
            return unavailable(BureauFailure.ERROR);
        }
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }

    private CreditCheckResult call(RestClient client, TaxId taxId) {
        try {
            ScoreResponse body = client.post()
                    .uri(SCORE_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ScoreRequest(taxId.value()))
                    .retrieve()
                    .body(ScoreResponse.class);
            if (body == null || body.score() == null) {
                log.warn("Credit bureau returned no score for {}", taxId);
                return unavailable(BureauFailure.ERROR);
            }
            return new CreditCheckResult.Success(new CreditScore(body.score()));
        } catch (InvalidDomainValueException e) {
            log.warn("Credit bureau returned an out-of-range score for {}", taxId);
            return unavailable(BureauFailure.ERROR);
        } catch (Exception e) {
            // Only the exception type is logged: messages could carry response bodies.
            log.warn("Credit bureau call failed for {}: {}", taxId, e.getClass().getSimpleName());
            return unavailable(isReadTimeout(e) ? BureauFailure.TIMEOUT : BureauFailure.ERROR);
        }
    }

    private static boolean isReadTimeout(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof HttpTimeoutException && !(t instanceof HttpConnectTimeoutException)) {
                return true;
            }
        }
        return false;
    }

    private RestClient buildRestClient(String baseUrl) {
        return RestClient.builder().requestFactory(requestFactory).baseUrl(baseUrl).build();
    }

    private static CreditCheckResult unavailable(BureauFailure reason) {
        return new CreditCheckResult.Unavailable(reason);
    }

    private static ExecutorService newBoundedExecutor() {
        AtomicInteger threadNumber = new AtomicInteger();
        ThreadFactory threads = runnable -> {
            Thread thread = new Thread(runnable, "credit-bureau-" + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        return new ThreadPoolExecutor(POOL_SIZE, POOL_SIZE, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY), threads, new ThreadPoolExecutor.AbortPolicy());
    }

    /** Vendor request. {@code toString()} is masked; Jackson serializes the full value. */
    record ScoreRequest(String taxId) {
        @Override
        public String toString() {
            return "ScoreRequest[taxId=**-***" + taxId.substring(taxId.length() - 4) + "]";
        }
    }

    record ScoreResponse(Integer score) {
    }
}
