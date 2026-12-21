package com.clicklease.leasedemoapp.lease.domain;

/** PROCESSING is internal (claimed, bureau call in flight); the others are outcomes. */
public enum ApplicationStatus {
    PROCESSING,
    APPROVED,
    DECLINED,
    PENDING
}
