package com.clicklease.leasedemoapp.mockbureau;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class CreditScoreScorerTest {

    private final CreditScoreScorer scorer = new CreditScoreScorer();

    /** Fixed values pin the algorithm; the three demo Tax IDs cover each decision band. */
    @ParameterizedTest
    @CsvSource({
            "12-3456789, 466",  // demo: below 650, always Declined
            "11-1111111, 699",  // demo: 650–699, Approved up to $25,000, Declined above
            "55-5555555, 734",  // demo: 700+, always Approved
            "33-3333333, 316",
            "99-9999999, 826"
    })
    void scoreIsFixedForKnownTaxIds(String taxId, int expected) {
        assertThat(scorer.score(taxId)).isEqualTo(expected);
    }

    @Test
    void sameTaxIdAlwaysGivesSameScore() {
        assertThat(scorer.score("12-3456789")).isEqualTo(scorer.score("12-3456789"));
    }

    @Test
    void scoreIsAlwaysWithin300To850() {
        for (int i = 0; i < 10_000; i++) {
            String taxId = String.format("%02d-%07d", i % 100, i * 7919);
            assertThat(scorer.score(taxId)).isBetween(300, 850);
        }
    }
}
