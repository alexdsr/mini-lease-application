package com.clicklease.leasedemoapp.lease.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CreditScoreTest {

    @ParameterizedTest
    @ValueSource(ints = {300, 850})
    void acceptsInclusiveBounds(int value) {
        assertThat(new CreditScore(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(ints = {299, 851})
    void rejectsOutOfRange(int value) {
        assertThatThrownBy(() -> new CreditScore(value)).isInstanceOf(InvalidDomainValueException.class);
    }
}
