package com.shms.service;

/** Validation and safe formatting for clinician-entered consultation notes. */
public final class ConsultationInput {
    private ConsultationInput() { }

    public static String notes(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Enter care notes.");
        String cleaned = value.strip().replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", "");
        if (cleaned.length() > 10000) throw new IllegalArgumentException("Care notes must be 10,000 characters or fewer.");
        return cleaned;
    }

    public static String notes(String chiefComplaint, String findings, String advice, String followUp, String referral) {
        StringBuilder notes = new StringBuilder();
        append(notes, "Chief complaint", chiefComplaint);
        append(notes, "Clinical findings", findings);
        append(notes, "Medical advice and care instructions", advice);
        append(notes, "Follow-up", followUp);
        append(notes, "Referral", referral);
        if (notes.isEmpty()) throw new IllegalArgumentException("Enter the consultation findings or advice.");
        if (notes.length() > 10000) throw new IllegalArgumentException("Consultation notes must be 10,000 characters or fewer.");
        return notes.toString();
    }

    public static boolean hasMedicine(String name, String dosage, String frequency, String duration) {
        return present(name) || present(dosage) || present(frequency) || present(duration);
    }

    public static void validateMedicine(String name, String dosage, String frequency, String duration) {
        if (hasMedicine(name, dosage, frequency, duration)
                && (!present(name) || !present(dosage) || !present(frequency) || !present(duration))) {
            throw new IllegalArgumentException("For a prescription, enter medicine, dosage, frequency, and duration together.");
        }
    }

    private static void append(StringBuilder notes, String label, String value) {
        if (!present(value)) return;
        String cleaned = value.strip().replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", "");
        if (cleaned.length() > 5000) throw new IllegalArgumentException(label + " must be 5,000 characters or fewer.");
        if (!notes.isEmpty()) notes.append("\n\n");
        notes.append(label).append(":\n").append(cleaned);
    }

    private static boolean present(String value) { return value != null && !value.isBlank(); }
}
