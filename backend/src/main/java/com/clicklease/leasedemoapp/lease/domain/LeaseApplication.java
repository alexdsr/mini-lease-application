package com.clicklease.leasedemoapp.lease.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * A lease application row. Read-only (D18): rows are created, claimed and decided only through the
 * guarded native queries in {@code LeaseApplicationRepository}, because the duplicate-call
 * guarantees need conditional SQL on every write. Getters return domain value objects.
 */
@Entity
@Immutable
@Table(name = "lease_application")
public class LeaseApplication {

    @Id
    private Long id;

    @Column(name = "idempotency_key")
    private UUID idempotencyKey;

    @Column(name = "business_name")
    private String businessName;

    @Column(name = "owner_full_name")
    private String ownerFullName;

    private String email;

    /** CHAR(10) in the schema; tell Hibernate so ddl-auto=validate accepts bpchar. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "tax_id", length = 10)
    private String taxId;

    @Column(name = "equipment_description")
    private String equipmentDescription;

    @Column(name = "amount_usd")
    private int amountUsd;

    @Enumerated(EnumType.STRING)
    private ApplicationStatus status;

    @Column(name = "credit_score")
    private Short creditScore;

    @Column(name = "decision_reason")
    private String decisionReason;

    @Column(name = "bureau_attempts")
    private int bureauAttempts;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected LeaseApplication() {
        // for JPA
    }

    public Long id() {
        return id;
    }

    public UUID idempotencyKey() {
        return idempotencyKey;
    }

    public String businessName() {
        return businessName;
    }

    public String ownerFullName() {
        return ownerFullName;
    }

    public String email() {
        return email;
    }

    /** Full value via {@link TaxId#value()}; {@link TaxId#toString()} is masked. */
    public TaxId taxId() {
        return new TaxId(taxId);
    }

    public String equipmentDescription() {
        return equipmentDescription;
    }

    public LeaseAmount amount() {
        return new LeaseAmount(amountUsd);
    }

    public ApplicationStatus status() {
        return status;
    }

    /** Present only for APPROVED and DECLINED. */
    public Optional<CreditScore> creditScore() {
        return Optional.ofNullable(creditScore).map(s -> new CreditScore(s));
    }

    public String decisionReason() {
        return decisionReason;
    }

    public int bureauAttempts() {
        return bureauAttempts;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    /** Null while PROCESSING or PENDING. */
    public Instant decidedAt() {
        return decidedAt;
    }

    /** Masked: never prints the full Tax ID or personal fields. */
    @Override
    public String toString() {
        return "LeaseApplication[id=" + id + ", status=" + status + ", taxId=" + taxId().masked() + "]";
    }
}
