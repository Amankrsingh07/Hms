package com.shms.service;

import java.util.Locale;

public class TriageService {
    public Result assess(String symptoms, String warningSigns, int severity) {
        if (symptoms == null || symptoms.isBlank() || symptoms.length() > 2000) {
            throw new IllegalArgumentException("Describe your symptoms in 1 to 2,000 characters.");
        }
        if (warningSigns != null && warningSigns.length() > 2000) {
            throw new IllegalArgumentException("Warning signs must be 2,000 characters or fewer.");
        }
        if (severity < 1 || severity > 10) {
            throw new IllegalArgumentException("Severity must be between 1 and 10.");
        }

        String text = ((symptoms == null ? "" : symptoms) + " " + (warningSigns == null ? "" : warningSigns)).toLowerCase(Locale.ROOT);
        if (containsAny(text, "chest pain", "difficulty breathing", "unconscious", "stroke", "severe bleeding", "seizure", "suicidal")) {
            return new Result("EMERGENCY", "Emergency warning signs are present. Seek immediate emergency medical attention now. Do not wait for online advice.");
        }
        if (severity >= 8 || containsAny(text, "high fever", "severe pain", "blood", "confusion", "dehydration")) {
            return new Result("HIGH", "Prompt medical evaluation is recommended. Contact the hospital or visit urgent care soon.");
        }
        if (severity >= 5 || containsAny(text, "fever", "vomiting", "infection", "dizziness")) {
            return new Result("MODERATE", "Medical consultation is recommended soon. Monitor symptoms and book an appointment.");
        }
        return new Result("LOW", "Routine consultation may be appropriate. Low urgency does not guarantee safety; seek care if symptoms worsen.");
    }

    private boolean containsAny(String text, String... words) {
        for (String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    public static class Result {
        private final String urgency;
        private final String guidance;

        public Result(String urgency, String guidance) {
            this.urgency = urgency;
            this.guidance = guidance;
        }

        public String getUrgency() {
            return urgency;
        }

        public String getGuidance() {
            return guidance;
        }
    }
}
