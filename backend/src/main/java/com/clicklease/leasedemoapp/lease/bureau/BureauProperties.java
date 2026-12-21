package com.clicklease.leasedemoapp.lease.bureau;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Bureau adapter settings ({@code bureau.*} in application.yml).
 *
 * @param baseUrl        vendor base URL; blank means this app's own mock bureau on the port the
 *                       embedded server actually started on (also correct for random test ports)
 * @param timeout        overall deadline for one call, from submission to parsed body
 * @param connectTimeout TCP connect timeout
 */
@ConfigurationProperties("bureau")
public record BureauProperties(String baseUrl, Duration timeout, Duration connectTimeout) {
}
