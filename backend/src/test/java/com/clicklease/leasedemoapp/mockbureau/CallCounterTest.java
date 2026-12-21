package com.clicklease.leasedemoapp.mockbureau;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;

class CallCounterTest {

    @Test
    void costIsCallsTimesOneFifty() {
        CallCounter counter = new CallCounter();
        assertThat(counter.costUsd()).isEqualByComparingTo("0");

        counter.increment();
        counter.increment();
        counter.increment();

        assertThat(counter.calls()).isEqualTo(3);
        assertThat(counter.costUsd()).isEqualByComparingTo(new BigDecimal("4.50"));
    }

    @Test
    void countsEveryCallUnderConcurrency() throws InterruptedException {
        CallCounter counter = new CallCounter();
        int threads = 8;
        int callsPerThread = 1_000;
        CountDownLatch start = new CountDownLatch(1);
        List<Thread> workers = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            Thread worker = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < callsPerThread; i++) {
                    counter.increment();
                }
            });
            worker.start();
            workers.add(worker);
        }

        start.countDown();
        for (Thread worker : workers) {
            worker.join();
        }

        assertThat(counter.calls()).isEqualTo(threads * callsPerThread);
    }
}
