package com.clicklease.leasedemoapp.lease.web;

import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** Raw-JSON requests to the submit API, so tests control exactly what goes on the wire. */
final class ApplicationRequests {

    static final String PATH = "/api/applications";

    private ApplicationRequests() {
    }

    /** A complete body; {@code amountLiteral} is inserted as-is, e.g. {@code 1200.50}. */
    static String body(String taxId, String amountLiteral) {
        return """
                {"businessName":"Acme LLC","ownerFullName":"Jane Doe","email":"jane@acme.test",
                 "taxId":"%s","equipmentDescription":"Espresso machine","amountUsd":%s}
                """.formatted(taxId, amountLiteral);
    }

    static String body(String taxId, int amountUsd) {
        return body(taxId, String.valueOf(amountUsd));
    }

    /** POST with the given Idempotency-Key header value; null sends no header. */
    static ResponseEntity<String> submit(TestRestTemplate rest, String idempotencyKey, String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (idempotencyKey != null) {
            headers.set(LeaseApplicationController.IDEMPOTENCY_KEY, idempotencyKey);
        }
        return rest.exchange(PATH, HttpMethod.POST, new HttpEntity<>(json, headers), String.class);
    }
}
