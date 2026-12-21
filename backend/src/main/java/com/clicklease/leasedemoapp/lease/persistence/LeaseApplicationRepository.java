package com.clicklease.leasedemoapp.lease.persistence;

import com.clicklease.leasedemoapp.lease.domain.ApplicationStatus;
import com.clicklease.leasedemoapp.lease.domain.LeaseApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * All writes go through the three guarded native queries below (D18); the entity is read-only.
 * Each one decides atomically in the database whether the caller may proceed.
 */
public interface LeaseApplicationRepository extends JpaRepository<LeaseApplication, Long> {

    /**
     * Submit claim. Inserts a PROCESSING row with one bureau attempt, unless the idempotency key
     * already exists. Returns the new id, or empty for a replay (the caller must not call the bureau).
     */
    @Transactional
    @Query(value = """
            INSERT INTO lease_application
                (idempotency_key, business_name, owner_full_name, email, tax_id,
                 equipment_description, amount_usd, status, bureau_attempts)
            VALUES (:key, :businessName, :ownerFullName, :email, :taxId,
                    :equipmentDescription, :amountUsd, 'PROCESSING', 1)
            ON CONFLICT (idempotency_key) DO NOTHING
            RETURNING id
            """, nativeQuery = true)
    Optional<Long> insertIfAbsent(@Param("key") UUID key,
                                  @Param("businessName") String businessName,
                                  @Param("ownerFullName") String ownerFullName,
                                  @Param("email") String email,
                                  @Param("taxId") String taxId,
                                  @Param("equipmentDescription") String equipmentDescription,
                                  @Param("amountUsd") int amountUsd);

    /**
     * Retry claim. Moves a PENDING row (or a PROCESSING row untouched for over 30 seconds) to
     * PROCESSING and counts the attempt. Returns 1 if claimed, 0 otherwise (caller answers 409).
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE lease_application
               SET status = 'PROCESSING',
                   bureau_attempts = bureau_attempts + 1,
                   updated_at = now()
             WHERE id = :id
               AND (status = 'PENDING'
                    OR (status = 'PROCESSING' AND updated_at < now() - interval '30 seconds'))
            """, nativeQuery = true)
    int claimForRetry(@Param("id") long id);

    /**
     * Records the outcome of a bureau call, only if the row is still PROCESSING.
     * Returns 1 if written, 0 if the row was already decided (a late result is ignored).
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE lease_application
               SET status = :status,
                   credit_score = :creditScore,
                   decision_reason = :reason,
                   decided_at = :decidedAt,
                   updated_at = now()
             WHERE id = :id
               AND status = 'PROCESSING'
            """, nativeQuery = true)
    int finalizeIfProcessing(@Param("id") long id,
                             @Param("status") String status,
                             @Param("creditScore") Integer creditScore,
                             @Param("reason") String reason,
                             @Param("decidedAt") Instant decidedAt);

    Optional<LeaseApplication> findByIdempotencyKey(UUID idempotencyKey);

    List<LeaseApplication> findAllByOrderByCreatedAtDescIdDesc();

    List<LeaseApplication> findByStatusOrderByCreatedAtDescIdDesc(ApplicationStatus status);
}
