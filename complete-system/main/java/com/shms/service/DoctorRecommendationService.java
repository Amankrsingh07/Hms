package com.shms.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Navigation-only symptom routing. Mappings are suggestions, not diagnoses. */
public class DoctorRecommendationService {

    public List<String> specialties(String symptoms) {
        return List.of(); // Routing is configuration-driven; callers must supply active admin mappings.
    }

    public List<String> specialties(String symptoms, List<Map<String, Object>> mappings) {
        if (mappings == null || mappings.isEmpty()) return List.of();
        String text = normalize(symptoms);
        List<String> matches = new ArrayList<>();
        java.util.Set<String> seenSpecialties = new LinkedHashSet<>();
        for (Map<String, Object> mapping : mappings) {
            if (!Boolean.TRUE.equals(mapping.get("active"))) continue;
            String keyword = String.valueOf(mapping.get("symptom_keyword"));
            String specialty = String.valueOf(mapping.get("specialty")).trim();
            String canonical = canonicalSpecialty(specialty);
            if (!keyword.isBlank() && !canonical.isBlank() && text.contains(normalize(keyword)) && seenSpecialties.add(canonical)) matches.add(specialty);
        }
        return List.copyOf(matches);
    }

    public boolean matchesSpecialty(String doctorSpecialty, List<String> suggested) {
        return specialtyRank(doctorSpecialty, suggested) >= 0;
    }

    /** Returns actual eligible doctor rows that match any suggested specialty. */
    public List<Map<String, Object>> eligibleDoctorMatches(
            List<Map<String, Object>> doctors, List<String> suggested) {
        if (doctors == null || doctors.isEmpty() || suggested == null || suggested.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(doctors.stream()
                .filter(this::isEligibleDoctor)
                .filter(doctor -> specialtyRank(String.valueOf(doctor.get("specialization")), suggested) >= 0)
                .sorted(Comparator.comparingInt(doctor -> specialtyRank(
                        String.valueOf(doctor.get("specialization")), suggested)))
                .toList());
    }

    /** Keeps the same active-user, active-department, and not-on-leave requirements as appointments. */
    public boolean isEligibleDoctor(Map<String, Object> doctor) {
        if (doctor == null
                || !"DOCTOR".equalsIgnoreCase(clean(doctor.get("role")))
                || !"ACTIVE".equalsIgnoreCase(clean(doctor.get("status")))) {
            return false;
        }
        Object departmentId = doctor.get("department_id");
        if (departmentId != null && !asBoolean(doctor.get("department_active"))) {
            return false;
        }
        return !clean(doctor.get("availability_notes")).toLowerCase(Locale.ROOT).contains("leave");
    }

    /** Rank within the user's suggested specialties, or -1 when no specialty matches. */
    public int specialtyRank(String doctorSpecialty, List<String> suggested) {
        if (doctorSpecialty == null || suggested == null || suggested.isEmpty()) return -1;
        List<String> doctorLabels = specialtyLabels(doctorSpecialty);
        for (int i = 0; i < suggested.size(); i++) {
            String expected = canonicalSpecialty(suggested.get(i));
            if (!expected.isEmpty() && doctorLabels.contains(expected)) return i;
        }
        return -1;
    }

    public String explanation(String specialty) {
        return "This specialty is suggested by a symptom keyword match. It is an estimate, not a diagnosis.";
    }

    private String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N} ]", " ").replaceAll("\\s+", " ").trim();
    }

    private List<String> specialtyLabels(String value) {
        List<String> labels = new ArrayList<>();
        for (String label : value.split("[,;/|]+")) {
            String canonical = canonicalSpecialty(label);
            if (!canonical.isEmpty() && !labels.contains(canonical)) labels.add(canonical);
        }
        return labels;
    }

    private String canonicalSpecialty(String value) {
        String normalized = normalize(value);
        return switch (normalized) {
            // The existing doctor registry uses "Internal Medicine" for primary care.
            case "internal medicine", "family medicine", "general practice", "primary care" -> "general medicine";
            case "dermatologist" -> "dermatology";
            default -> normalized;
        };
    }

    private String clean(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private boolean asBoolean(Object value) {
        if (value instanceof Boolean bool) return bool;
        if (value instanceof Number number) return number.intValue() != 0;
        return "true".equalsIgnoreCase(clean(value)) || "1".equals(clean(value));
    }
}
