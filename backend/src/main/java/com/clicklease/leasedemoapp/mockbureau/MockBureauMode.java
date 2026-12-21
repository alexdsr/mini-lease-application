package com.clicklease.leasedemoapp.mockbureau;

/** How the mock vendor behaves. Switched at runtime through {@code PUT /mock-bureau/mode} (demo-only). */
public enum MockBureauMode {
    /** Realistic: 200 ms to 3 s delay, about 10% HTTP 500 and 10% bounded 5 s hang. */
    RANDOM,
    /** Every call fails immediately with HTTP 500. */
    FAIL,
    /** Every call answers with a valid score after 3 s: too late for the 2 s deadline. */
    SLOW,
    /** Every call answers with a valid score after 200 ms. */
    SUCCESS
}
