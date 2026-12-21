package com.clicklease.leasedemoapp.mockbureau;

/** Simulated vendor latency. Replaced in unit tests so they don't really wait. */
@FunctionalInterface
public interface Sleeper {

    void sleep(long millis) throws InterruptedException;
}
