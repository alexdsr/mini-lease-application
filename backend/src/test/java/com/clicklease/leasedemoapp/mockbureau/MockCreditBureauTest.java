package com.clicklease.leasedemoapp.mockbureau;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

/** Each mode with scripted randomness and a recording sleeper: no real randomness, no real waiting. */
class MockCreditBureauTest {

    private static final String TAX_ID = "12-3456789";
    private static final int SCORE = 466;

    private final ScriptedRandom random = new ScriptedRandom();
    private final List<Long> sleeps = new ArrayList<>();
    private final MockCreditBureau bureau =
            new MockCreditBureau(new CreditScoreScorer(), random, sleeps::add);

    @Test
    void defaultModeIsRandom() {
        assertThat(bureau.mode()).isEqualTo(MockBureauMode.RANDOM);
    }

    @Test
    void successModeAnswersWithScoreAfterShortDelay() throws InterruptedException {
        bureau.setMode(MockBureauMode.SUCCESS);

        assertThat(bureau.respond(TAX_ID)).isEqualTo(OptionalInt.of(SCORE));
        assertThat(sleeps).containsExactly(200L);
    }

    @Test
    void failModeFailsImmediately() throws InterruptedException {
        bureau.setMode(MockBureauMode.FAIL);

        assertThat(bureau.respond(TAX_ID)).isEmpty();
        assertThat(sleeps).isEmpty();
    }

    @Test
    void slowModeAnswersWithValidScoreAfterThreeSeconds() throws InterruptedException {
        bureau.setMode(MockBureauMode.SLOW);

        assertThat(bureau.respond(TAX_ID)).isEqualTo(OptionalInt.of(SCORE));
        assertThat(sleeps).containsExactly(3_000L);
    }

    @Test
    void randomModeSucceedsAfterRandomDelay() throws InterruptedException {
        random.script(20, 1_234);

        assertThat(bureau.respond(TAX_ID)).isEqualTo(OptionalInt.of(SCORE));
        assertThat(sleeps).containsExactly(1_234L);
    }

    @Test
    void randomModeErrorsAfterRandomDelay() throws InterruptedException {
        random.script(9, 800);

        assertThat(bureau.respond(TAX_ID)).isEmpty();
        assertThat(sleeps).containsExactly(800L);
    }

    @Test
    void randomModeHangIsBoundedAtFiveSeconds() throws InterruptedException {
        random.script(19);

        assertThat(bureau.respond(TAX_ID)).isEmpty();
        assertThat(sleeps).containsExactly(5_000L);
    }

    @Test
    void randomModeAsksForRollAndDelayInDocumentedRanges() throws InterruptedException {
        random.script(50, 1_000);

        bureau.respond(TAX_ID);

        assertThat(random.requestedRanges).containsExactly("0..100", "200..3001");
    }

    /** Returns scripted values and records the ranges it was asked for. */
    private static final class ScriptedRandom implements RandomSource {
        private final Deque<Integer> values = new ArrayDeque<>();
        private final List<String> requestedRanges = new ArrayList<>();

        void script(int... next) {
            for (int value : next) {
                values.add(value);
            }
        }

        @Override
        public int nextInt(int origin, int bound) {
            requestedRanges.add(origin + ".." + bound);
            return values.removeFirst();
        }
    }
}
