package com.clicklease.leasedemoapp.mockbureau;

/** Source of randomness for the mock vendor. Replaced in tests so they are deterministic. */
@FunctionalInterface
public interface RandomSource {

    /** Returns a value from {@code origin} (inclusive) to {@code bound} (exclusive). */
    int nextInt(int origin, int bound);
}
