package com.shms.service;

import com.shms.util.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Set;

public class TriageService {
    private static final Set<String> EMERGENCY_FLAGS = Set.of(
        "UNCONSCIOUS", "BREATHING", "BLEEDING", "CHEST_PAIN", "STROKE", "ALLERGIC_REACTION");
    public record Assessment(String urgency, String guidance) { }

    public Assessment classify(int severity, Set<String> selectedFlags) {
        if (severity < 1 || severity > 10) throw new IllegalArgumentException("Severity must be from 1 to 10.");
        Set<String> flags = selectedFlags == null ? Set.of() : Set.copyOf(selectedFlags);
        if (!EMERGENCY_FLAGS.containsAll(flags)) throw new IllegalArgumentException("Unsupported warning sign.");
        if (!flags.isEmpty()) return new Assessment("EMERGENCY", "Your answers include a warning sign that may need immediate care. Contact your local emergency service or go to the nearest emergency department now. Do not wait for an online assessment.");
        if (severity >= 8) return new Assessment("HIGH", "Arrange prompt medical evaluation. If symptoms become severe or you develop an emergency warning sign, seek emergency help now.");
        if (severity >= 4) return new Assessment("MODERATE", "Contact a qualified healthcare professional soon for advice, especially if symptoms persist or worsen.");
        return new Assessment("LOW", "Routine medical advice may be appropriate if symptoms persist. Seek urgent help if symptoms worsen or an emergency warning sign appears.");
    }

    public Assessment save(long userId, String symptoms, String duration, int severity, Set<String> flags) throws SQLException {
        String cleanedSymptoms = symptoms == null ? "" : symptoms.trim();
        String cleanedDuration = duration == null ? "" : duration.trim();
        if (cleanedSymptoms.length() < 3 || cleanedSymptoms.length() > 2000) throw new IllegalArgumentException("Describe symptoms using 3 to 2000 characters.");
        if (cleanedDuration.length() > 120) throw new IllegalArgumentException("Duration must be 120 characters or fewer.");
        Assessment result = classify(severity, flags);
        String sql = "INSERT INTO triage_assessments(patient_id,symptoms,duration,severity,warning_signs,urgency,guidance) "
            + "SELECT p.id,?,?,?,?,?,? FROM patients p WHERE p.user_id=?";
        try (Connection c = Database.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, cleanedSymptoms);
            ps.setString(2, cleanedDuration.isEmpty() ? null : cleanedDuration);
            ps.setInt(3, severity);
            ps.setString(4, toJson(flags));
            ps.setString(5, result.urgency());
            ps.setString(6, result.guidance());
            ps.setLong(7, userId);
            if (ps.executeUpdate() != 1) throw new SQLException("Patient profile was not found");
        }
        return result;
    }

    private String toJson(Set<String> flags) {
        return "[" + flags.stream().sorted().map(value -> "\"" + value + "\"").collect(java.util.stream.Collectors.joining(",")) + "]";
    }
}
