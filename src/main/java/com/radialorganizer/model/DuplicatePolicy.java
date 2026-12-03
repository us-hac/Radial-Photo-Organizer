package com.radialorganizer.model;

public enum DuplicatePolicy {
    RENAME,
    SKIP,
    CANCEL;

    public static DuplicatePolicy fromString(String value) {
        if (value == null || value.isBlank()) {
            return RENAME;
        }
        try {
            return DuplicatePolicy.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return RENAME;
        }
    }
}
