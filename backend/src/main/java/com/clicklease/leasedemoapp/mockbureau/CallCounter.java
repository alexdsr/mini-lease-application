package com.clicklease.leasedemoapp.mockbureau;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Counts every call to the mock vendor, failures and hangs included, since each one is billed.
 * In memory: resets when the app restarts (documented decision D17).
 */
@Component
public class CallCounter {

    static final BigDecimal COST_PER_CALL_USD = new BigDecimal("1.50");

    private final AtomicLong calls = new AtomicLong();

    /** Records one call and returns the new total. */
    public long increment() {
        return calls.incrementAndGet();
    }

    public long calls() {
        return calls.get();
    }

    public BigDecimal costUsd() {
        return COST_PER_CALL_USD.multiply(BigDecimal.valueOf(calls.get()));
    }
}
