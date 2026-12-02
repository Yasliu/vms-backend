package com.vms.service;

import java.util.Locale;

/** Small helpers for tidying user-entered text before it is stored or compared. */
final class Text {

    private Text() {
    }

    /** Trims; blank becomes null so optional fields are stored consistently. */
    static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Trim, collapse inner whitespace and upper-case: the stored form of identifiers like licence numbers. */
    static String normalizeCode(String raw) {
        return raw.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }
}
