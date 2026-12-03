package com.vms.exception;

/** An uploaded file is over the size limit. Mapped to HTTP 413. */
public class FileTooLargeException extends RuntimeException {

    public FileTooLargeException() {
        super("The file is too large. The limit is 5 MB.");
    }
}
