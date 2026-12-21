package com.clicklease.leasedemoapp.lease.web;

import com.clicklease.leasedemoapp.lease.domain.LeaseAmount;
import com.clicklease.leasedemoapp.lease.domain.TaxId;
import com.clicklease.leasedemoapp.lease.service.SubmitCommand;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/applications}. Sizes match the database columns. Messages are fixed
 * text and never include the rejected value. {@link #toString()} masks the Tax ID.
 *
 * <p>{@code amountUsd} is an {@code Integer} and Jackson's float-to-int coercion is disabled, so
 * {@code 1200.50} is rejected instead of being truncated.
 */
public record SubmitApplicationRequest(
        @NotBlank(message = "Business name is required")
        @Size(max = 200, message = "Business name must be at most 200 characters")
        String businessName,

        @NotBlank(message = "Owner full name is required")
        @Size(max = 200, message = "Owner full name must be at most 200 characters")
        String ownerFullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Enter a valid email address")
        @Size(max = 254, message = "Email must be at most 254 characters")
        String email,

        @NotNull(message = "Tax ID is required")
        @Pattern(regexp = "^\\d{2}-\\d{7}$", message = "Use the format XX-XXXXXXX")
        String taxId,

        @NotBlank(message = "Equipment description is required")
        @Size(max = 1000, message = "Equipment description must be at most 1000 characters")
        String equipmentDescription,

        @NotNull(message = "Amount is required")
        @Min(value = LeaseAmount.MIN_USD, message = "Amount must be between $500 and $50,000")
        @Max(value = LeaseAmount.MAX_USD, message = "Amount must be between $500 and $50,000")
        Integer amountUsd) {

    /** Call only after validation has passed. */
    SubmitCommand toCommand() {
        return new SubmitCommand(businessName, ownerFullName, email, new TaxId(taxId),
                equipmentDescription, new LeaseAmount(amountUsd));
    }

    @Override
    public String toString() {
        return "SubmitApplicationRequest[taxId=" + maskedTaxId() + ", amountUsd=" + amountUsd + "]";
    }

    private String maskedTaxId() {
        if (taxId == null) {
            return null;
        }
        return taxId.matches("^\\d{2}-\\d{7}$") ? new TaxId(taxId).masked() : "[invalid]";
    }
}
