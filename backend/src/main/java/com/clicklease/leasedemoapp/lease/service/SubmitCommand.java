package com.clicklease.leasedemoapp.lease.service;

import com.clicklease.leasedemoapp.lease.domain.LeaseAmount;
import com.clicklease.leasedemoapp.lease.domain.TaxId;

/** A validated new application. {@link #toString()} shows only the masked Tax ID. */
public record SubmitCommand(String businessName,
                            String ownerFullName,
                            String email,
                            TaxId taxId,
                            String equipmentDescription,
                            LeaseAmount amount) {

    @Override
    public String toString() {
        return "SubmitCommand[taxId=" + taxId + ", amountUsd=" + (amount == null ? null : amount.usd()) + "]";
    }
}
