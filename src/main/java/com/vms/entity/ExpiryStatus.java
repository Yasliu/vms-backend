package com.vms.entity;

/** How close a date such as a document or licence expiry is. Computed on read, never stored. */
public enum ExpiryStatus {
    EXPIRED,
    EXPIRING_SOON,
    VALID,
    NO_EXPIRY
}
