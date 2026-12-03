package com.vms.service;

import java.util.Optional;

/**
 * Decides what an uploaded file really is by looking at its first bytes, never at the name or the
 * Content-Type the client claims. Only PDF, PNG and JPEG are accepted.
 */
public final class FileTypes {

    public record Detected(String contentType, String extension) {
    }

    private FileTypes() {
    }

    public static Optional<Detected> detect(byte[] data) {
        if (startsWith(data, '%', 'P', 'D', 'F', '-')) {
            return Optional.of(new Detected("application/pdf", "pdf"));
        }
        if (startsWith(data, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return Optional.of(new Detected("image/png", "png"));
        }
        if (startsWith(data, 0xFF, 0xD8, 0xFF)) {
            return Optional.of(new Detected("image/jpeg", "jpg"));
        }
        return Optional.empty();
    }

    private static boolean startsWith(byte[] data, int... prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((data[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * A safe display name: no path, no control characters or quotes, at most 120 characters, and an
     * extension that matches the real type. Falls back to "document.ext".
     */
    public static String safeName(String original, String extension) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[\\p{Cntrl}\"<>|:*?]", "").trim();
        int dot = name.lastIndexOf('.');
        String base = dot >= 0 ? name.substring(0, dot).trim() : name;
        if (base.isEmpty()) {
            base = "document";
        }
        if (base.length() > 120) {
            base = base.substring(0, 120);
        }
        return base + "." + extension;
    }
}
