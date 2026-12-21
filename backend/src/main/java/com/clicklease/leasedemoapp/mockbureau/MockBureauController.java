package com.clicklease.leasedemoapp.mockbureau;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/**
 * The "vendor": a mock credit bureau served by this app and called over real HTTP (decision D9).
 * The mode endpoint is always enabled and is for demos only (decision D10).
 */
@RestController
@RequestMapping("/mock-bureau")
public class MockBureauController {

    private static final Logger log = LoggerFactory.getLogger(MockBureauController.class);
    private static final Pattern TAX_ID = Pattern.compile("^\\d{2}-\\d{7}$");

    private final MockCreditBureau bureau;
    private final CallCounter counter;

    public MockBureauController(MockCreditBureau bureau, CallCounter counter) {
        this.bureau = bureau;
        this.counter = counter;
    }

    @PostMapping("/credit-score")
    public ResponseEntity<Map<String, Object>> creditScore(@RequestBody CreditScoreRequest request)
            throws InterruptedException {
        long call = counter.increment();
        MockBureauMode mode = bureau.mode();
        log.info("Mock bureau call #{} for {} in mode {}", call, request, mode);
        if (request.taxId() == null || !TAX_ID.matcher(request.taxId()).matches()) {
            return ResponseEntity.badRequest().body(Map.of("error", "taxId must use the format XX-XXXXXXX"));
        }
        OptionalInt score = bureau.respond(request.taxId());
        if (score.isEmpty()) {
            log.info("Mock bureau call #{} failed", call);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "credit bureau unavailable"));
        }
        return ResponseEntity.ok(Map.of("score", score.getAsInt()));
    }

    @GetMapping("/stats")
    public StatsResponse stats() {
        return new StatsResponse(counter.calls(), counter.costUsd());
    }

    @PutMapping("/mode")
    public ResponseEntity<Void> mode(@RequestBody ModeRequest request) {
        if (request.mode() == null) {
            return ResponseEntity.badRequest().build();
        }
        bureau.setMode(request.mode());
        log.info("Mock bureau mode set to {}", request.mode());
        return ResponseEntity.noContent().build();
    }

    /** Vendor request. {@code toString()} is masked so the full Tax ID never reaches the logs. */
    public record CreditScoreRequest(String taxId) {
        @Override
        public String toString() {
            String masked = taxId == null || taxId.length() < 4
                    ? "****"
                    : "**-***" + taxId.substring(taxId.length() - 4);
            return "CreditScoreRequest[taxId=" + masked + "]";
        }
    }

    public record StatsResponse(long calls, BigDecimal costUsd) {
    }

    public record ModeRequest(MockBureauMode mode) {
    }
}
