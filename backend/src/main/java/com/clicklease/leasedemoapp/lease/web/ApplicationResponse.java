package com.clicklease.leasedemoapp.lease.web;

import com.clicklease.leasedemoapp.lease.domain.ApplicationStatus;
import com.clicklease.leasedemoapp.lease.domain.CreditScore;
import com.clicklease.leasedemoapp.lease.domain.LeaseApplication;

import java.time.Instant;

/** One application as returned by the API. Only the masked Tax ID is exposed. */
public record ApplicationResponse(
        long id,
        ApplicationStatus status,
        String reason,
        Integer creditScore,
        String taxIdMasked,
        String businessName,
        String ownerFullName,
        String email,
        String equipmentDescription,
        int amountUsd,
        int bureauAttempts,
        Instant createdAt,
        Instant updatedAt,
        Instant decidedAt) {

    static ApplicationResponse from(LeaseApplication app) {
        return new ApplicationResponse(
                app.id(),
                app.status(),
                app.decisionReason(),
                app.creditScore().map(CreditScore::value).orElse(null),
                app.taxId().masked(),
                app.businessName(),
                app.ownerFullName(),
                app.email(),
                app.equipmentDescription(),
                app.amount().usd(),
                app.bureauAttempts(),
                app.createdAt(),
                app.updatedAt(),
                app.decidedAt());
    }
}
