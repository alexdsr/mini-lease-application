package com.clicklease.leasedemoapp.lease.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class TaxIdTest {

    @Test
    void acceptsValidFormat() {
        assertThat(new TaxId("12-3456789").value()).isEqualTo("12-3456789");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"123456789", "12-345678", "12-34567890", "ab-cdefghi", "12 3456789",
            "123-456789", " 12-3456789", "12-3456789 "})
    void rejectsInvalidFormatWithoutEchoingInput(String input) {
        Throwable thrown = catchThrowable(() -> new TaxId(input));

        assertThat(thrown).isInstanceOf(InvalidDomainValueException.class);
        assertThat(thrown.getMessage()).isEqualTo("Tax ID must use the format XX-XXXXXXX");
        if (input != null && !input.isBlank()) {
            assertThat(thrown.getMessage()).doesNotContain(input.trim());
        }
    }

    @Test
    void masksAllButLastFourDigits() {
        assertThat(new TaxId("12-3456789").masked()).isEqualTo("**-***6789");
    }

    @Test
    void toStringIsMasked() {
        TaxId taxId = new TaxId("12-3456789");

        assertThat(String.valueOf(taxId)).isEqualTo("**-***6789");
        assertThat(taxId.toString()).doesNotContain("3456789");
    }
}
