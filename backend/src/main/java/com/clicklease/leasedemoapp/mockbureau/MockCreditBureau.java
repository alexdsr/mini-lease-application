package com.clicklease.leasedemoapp.mockbureau;

import org.springframework.stereotype.Component;

import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicReference;

/** Vendor behaviour for one call, per the current {@link MockBureauMode}. */
@Component
public class MockCreditBureau {

    static final long SUCCESS_DELAY_MS = 200;
    static final long SLOW_DELAY_MS = 3_000;
    static final long HANG_MS = 5_000;
    static final int MIN_DELAY_MS = 200;
    static final int MAX_DELAY_MS = 3_000;
    /** RANDOM mode: rolls 0–9 are HTTP 500, 10–19 are a hang, 20–99 succeed (~20% failures). */
    static final int ERROR_ROLLS = 10;
    static final int HANG_ROLLS = 10;

    private final CreditScoreScorer scorer;
    private final RandomSource random;
    private final Sleeper sleeper;
    private final AtomicReference<MockBureauMode> mode = new AtomicReference<>(MockBureauMode.RANDOM);

    public MockCreditBureau(CreditScoreScorer scorer, RandomSource random, Sleeper sleeper) {
        this.scorer = scorer;
        this.random = random;
        this.sleeper = sleeper;
    }

    public MockBureauMode mode() {
        return mode.get();
    }

    public void setMode(MockBureauMode newMode) {
        mode.set(newMode);
    }

    /**
     * Blocks for the simulated latency, then returns the score, or empty when the vendor fails
     * (answered as HTTP 500). A hang is bounded at 5 s so request threads are always released.
     */
    public OptionalInt respond(String taxId) throws InterruptedException {
        switch (mode.get()) {
            case SUCCESS -> {
                sleeper.sleep(SUCCESS_DELAY_MS);
                return OptionalInt.of(scorer.score(taxId));
            }
            case SLOW -> {
                sleeper.sleep(SLOW_DELAY_MS);
                return OptionalInt.of(scorer.score(taxId));
            }
            case FAIL -> {
                return OptionalInt.empty();
            }
            default -> {
                return respondRandomly(taxId);
            }
        }
    }

    private OptionalInt respondRandomly(String taxId) throws InterruptedException {
        int roll = random.nextInt(0, 100);
        if (roll < ERROR_ROLLS) {
            sleeper.sleep(randomDelay());
            return OptionalInt.empty();
        }
        if (roll < ERROR_ROLLS + HANG_ROLLS) {
            sleeper.sleep(HANG_MS);
            return OptionalInt.empty();
        }
        sleeper.sleep(randomDelay());
        return OptionalInt.of(scorer.score(taxId));
    }

    private int randomDelay() {
        return random.nextInt(MIN_DELAY_MS, MAX_DELAY_MS + 1);
    }
}
