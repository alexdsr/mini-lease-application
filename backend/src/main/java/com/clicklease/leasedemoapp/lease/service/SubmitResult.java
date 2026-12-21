package com.clicklease.leasedemoapp.lease.service;

import com.clicklease.leasedemoapp.lease.domain.LeaseApplication;

/**
 * @param application the stored application
 * @param created     true if this request created it (and called the bureau); false for a replay
 */
public record SubmitResult(LeaseApplication application, boolean created) {
}
