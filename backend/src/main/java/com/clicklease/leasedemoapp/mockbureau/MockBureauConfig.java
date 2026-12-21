package com.clicklease.leasedemoapp.mockbureau;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ThreadLocalRandom;

/** Real randomness and real sleeping for the running app. */
@Configuration
class MockBureauConfig {

    @Bean
    RandomSource randomSource() {
        return (origin, bound) -> ThreadLocalRandom.current().nextInt(origin, bound);
    }

    @Bean
    Sleeper sleeper() {
        return Thread::sleep;
    }
}
