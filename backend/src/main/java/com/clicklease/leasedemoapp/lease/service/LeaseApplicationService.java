package com.clicklease.leasedemoapp.lease.service;

import com.clicklease.leasedemoapp.lease.bureau.CreditBureauClient;
import com.clicklease.leasedemoapp.lease.bureau.CreditCheckResult;
import com.clicklease.leasedemoapp.lease.domain.ApplicationStatus;
import com.clicklease.leasedemoapp.lease.domain.Decision;
import com.clicklease.leasedemoapp.lease.domain.DecisionPolicy;
import com.clicklease.leasedemoapp.lease.domain.LeaseAmount;
import com.clicklease.leasedemoapp.lease.domain.LeaseApplication;
import com.clicklease.leasedemoapp.lease.domain.TaxId;
import com.clicklease.leasedemoapp.lease.persistence.LeaseApplicationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Lease application use cases.
 *
 * <p>Deliberately has no {@code @Transactional}: each repository write is its own short
 * transaction, and the bureau call runs between them with no transaction open, so a slow vendor
 * never holds a database connection or lock.
 */
@Service
public class LeaseApplicationService {

    private static final Logger log = LoggerFactory.getLogger(LeaseApplicationService.class);

    private final LeaseApplicationRepository repository;
    private final CreditBureauClient bureau;

    public LeaseApplicationService(LeaseApplicationRepository repository, CreditBureauClient bureau) {
        this.repository = repository;
        this.bureau = bureau;
    }

    /**
     * Claims the idempotency key, then calls the bureau once and records the decision. A replay
     * of a known key returns the stored application as it is (possibly still PROCESSING) and
     * never calls the bureau.
     */
    public SubmitResult submit(UUID idempotencyKey, SubmitCommand command) {
        Optional<Long> claimed = repository.insertIfAbsent(idempotencyKey,
                command.businessName(), command.ownerFullName(), command.email(),
                command.taxId().value(), command.equipmentDescription(), command.amount().usd());

        if (claimed.isEmpty()) {
            LeaseApplication existing = repository.findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> new IllegalStateException("Idempotency key conflict without a stored row"));
            log.info("Replay of application {} ({}); no bureau call", existing.id(), existing.status());
            return new SubmitResult(existing, false);
        }

        long id = claimed.get();
        LeaseApplication saved = checkAndFinalize(id, command.taxId(), command.amount());
        log.info("Application {} for {} is {}", id, command.taxId(), saved.status());
        return new SubmitResult(saved, true);
    }

    /**
     * Retries a PENDING application (or one stuck in PROCESSING past the stale window). The
     * conditional claim decides atomically who may call the bureau; everyone else gets
     * {@link RetryNotAllowedException} without a call.
     */
    public LeaseApplication retry(long id) {
        if (repository.claimForRetry(id) == 0) {
            if (!repository.existsById(id)) {
                throw new ApplicationNotFoundException();
            }
            log.info("Retry of application {} refused; not claimable", id);
            throw new RetryNotAllowedException();
        }

        LeaseApplication claimed = repository.findById(id).orElseThrow(ApplicationNotFoundException::new);
        LeaseApplication saved = checkAndFinalize(id, claimed.taxId(), claimed.amount());
        log.info("Retry of application {} is {} (attempt {})", id, saved.status(), saved.bureauAttempts());
        return saved;
    }

    /** All applications newest first, or only those with the given status. */
    public List<LeaseApplication> list(ApplicationStatus status) {
        return status == null
                ? repository.findAllByOrderByCreatedAtDescIdDesc()
                : repository.findByStatusOrderByCreatedAtDescIdDesc(status);
    }

    public LeaseApplication get(long id) {
        return repository.findById(id).orElseThrow(ApplicationNotFoundException::new);
    }

    public Optional<LeaseApplication> findByIdempotencyKey(UUID idempotencyKey) {
        return repository.findByIdempotencyKey(idempotencyKey);
    }

    /**
     * Calls the bureau once for a row this caller has claimed (no transaction open), then records
     * the outcome only if the row is still PROCESSING. Returns the row as stored afterwards.
     */
    private LeaseApplication checkAndFinalize(long id, TaxId taxId, LeaseAmount amount) {
        Decision decision = decide(bureau.check(taxId), amount);
        int written = repository.finalizeIfProcessing(id, decision.status().name(),
                decision.score() == null ? null : decision.score().value(),
                decision.reason(),
                decision.status() == ApplicationStatus.PENDING ? null : Instant.now());
        if (written == 0) {
            log.warn("Application {} was no longer PROCESSING; bureau result ignored", id);
        }
        return repository.findById(id).orElseThrow(ApplicationNotFoundException::new);
    }

    private static Decision decide(CreditCheckResult result, LeaseAmount amount) {
        if (result instanceof CreditCheckResult.Success success) {
            return DecisionPolicy.decide(success.score(), amount);
        }
        return DecisionPolicy.bureauUnavailable(((CreditCheckResult.Unavailable) result).reason());
    }
}
