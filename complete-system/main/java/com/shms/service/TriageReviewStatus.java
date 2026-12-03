package com.shms.service;

import java.util.Locale;
import java.util.Set;

/** Canonical review-state values shared by the admin form and triage DAO. */
public final class TriageReviewStatus {
    private static final Set<String> VALID = Set.of("PENDING", "REVIEWED", "APPOINTMENT_BOOKED", "CLOSED");

    private TriageReviewStatus() { }

    public static String normalize(String submitted) {
        String status = submitted == null ? "" : submitted.strip().toUpperCase(Locale.ROOT);
        if (!VALID.contains(status)) {
            throw new IllegalArgumentException("Choose a valid review status.");
        }
        return status;
    }
}
