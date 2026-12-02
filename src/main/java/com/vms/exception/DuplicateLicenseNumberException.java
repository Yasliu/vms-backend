package com.vms.exception;

/** Another driver already has this licence number. Mapped to HTTP 409. */
public class DuplicateLicenseNumberException extends RuntimeException {

    private final String licenseNumber;

    public DuplicateLicenseNumberException(String licenseNumber) {
        super("A driver with licence number " + licenseNumber + " already exists");
        this.licenseNumber = licenseNumber;
    }

    public DuplicateLicenseNumberException(String licenseNumber, Throwable cause) {
        this(licenseNumber);
        initCause(cause);
    }

    public String getLicenseNumber() {
        return licenseNumber;
    }
}
