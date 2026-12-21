package com.clicklease.leasedemoapp.lease.web;

import com.clicklease.leasedemoapp.lease.service.ApplicationNotFoundException;
import com.clicklease.leasedemoapp.lease.service.LeaseApplicationService;
import com.clicklease.leasedemoapp.lease.service.SubmitResult;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/applications")
public class LeaseApplicationController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final LeaseApplicationService service;

    public LeaseApplicationController(LeaseApplicationService service) {
        this.service = service;
    }

    /** 201 when this request created the application; 200 when the key was already used. */
    @PostMapping
    public ResponseEntity<ApplicationResponse> submit(@RequestHeader(IDEMPOTENCY_KEY) UUID idempotencyKey,
                                                      @Valid @RequestBody SubmitApplicationRequest request) {
        SubmitResult result = service.submit(idempotencyKey, request.toCommand());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(ApplicationResponse.from(result.application()));
    }

    /** Lets the UI recover the result after a refresh, knowing only its idempotency key (D11). */
    @GetMapping("/by-key/{key}")
    public ApplicationResponse byKey(@PathVariable("key") UUID key) {
        return service.findByIdempotencyKey(key)
                .map(ApplicationResponse::from)
                .orElseThrow(ApplicationNotFoundException::new);
    }
}
