package com.clicklease.leasedemoapp.lease.domain;

import java.util.regex.Pattern;

/**
 * Business Tax ID in the format XX-XXXXXXX. {@link #toString()} is masked; the full value is
 * only available through {@link #value()}, used by the bureau adapter and persistence.
 */
public record TaxId(String value) {

    private static final Pattern FORMAT = Pattern.compile("^\\d{2}-\\d{7}$");

    public TaxId {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidDomainValueException("Tax ID must use the format XX-XXXXXXX");
        }
    }

    /** Returns the masked form, e.g. {@code **-***6789}. */
    public String masked() {
        return "**-***" + value.substring(value.length() - 4);
    }

    @Override
    public String toString() {
        return masked();
    }
}
