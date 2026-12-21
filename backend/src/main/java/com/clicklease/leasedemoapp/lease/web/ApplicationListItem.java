package com.clicklease.leasedemoapp.lease.web;

import com.clicklease.leasedemoapp.lease.domain.ApplicationStatus;
import com.clicklease.leasedemoapp.lease.domain.LeaseApplication;

import java.time.Instant;

/** One row of the applications list. Only the masked Tax ID is exposed. */
public record ApplicationListItem(
        long id,
        String businessName,
        int amountUsd,
        ApplicationStatus status,
        Instant createdAt,
        String taxIdMasked) {

    static ApplicationListItem from(LeaseApplication app) {
        return new ApplicationListItem(
                app.id(),
                app.businessName(),
                app.amount().usd(),
                app.status(),
                app.createdAt(),
                app.taxId().masked());
    }
}
