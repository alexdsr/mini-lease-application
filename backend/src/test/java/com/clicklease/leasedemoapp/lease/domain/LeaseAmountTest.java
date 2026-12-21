package com.clicklease.leasedemoapp.lease.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LeaseAmountTest {

    @ParameterizedTest
    @ValueSource(ints = {500, 50_000})
    void acceptsInclusiveBounds(int usd) {
        assertThat(new LeaseAmount(usd).usd()).isEqualTo(usd);
    }

    @ParameterizedTest
    @ValueSource(ints = {499, 50_001, 0, -1})
    void rejectsOutOfRange(int usd) {
        assertThatThrownBy(() -> new LeaseAmount(usd)).isInstanceOf(InvalidDomainValueException.class);
    }

    @ParameterizedTest
    @CsvSource({"500,false", "25000,false", "25001,true", "50000,true"})
    void overStandardLimitStartsAbove25000(int usd, boolean expected) {
        assertThat(new LeaseAmount(usd).isOverStandardLimit()).isEqualTo(expected);
    }
}
