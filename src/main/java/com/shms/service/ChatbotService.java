package com.shms.service;

import com.shms.util.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.stream.Collectors;

public class ChatbotService {
    public record Reply(String text) { }

    public Reply respond(long userId, String question) throws SQLException {
        String q = question == null ? "" : question.trim().toLowerCase(Locale.ROOT);
        if (q.isBlank()) return new Reply("Please enter a question about hospital services or your appointments.");
        if (containsAny(q, "appointment", "booking", "schedule") && containsAny(q, "status", "upcoming", "my", "next")) {
            return new Reply(ownUpcomingAppointments(userId));
        }
        if (q.contains("appointment") && containsAny(q, "how", "procedure", "process")) return new Reply("A visit is confirmed only when its pending or confirmed appointment appears in your account. This assistant cannot create bookings or confirm unconfigured doctor availability.");
        if (containsAny(q, "department", "specialty", "speciality")) return new Reply(listDepartments());
        if (containsAny(q, "doctor availability", "available doctor", "doctor schedule", "doctor timing")) {
            return new Reply("Live doctor schedules are not configured, so I cannot confirm availability. Please contact the hospital directly.");
        }
        if (containsAny(q, "report", "prescription", "medical record")) {
            return new Reply("Medical information is private and can only be provided to the authorized patient or care team. If you cannot access a record, contact the hospital staff.");
        }
        if (containsAny(q, "book", "appointment")) {
            return new Reply("Use the appointment service to request a visit. This assistant cannot confirm a booking or doctor time unless it appears in your account.");
        }
        if (containsAny(q, "help", "hello", "hi")) {
            return new Reply("I can list configured departments or check upcoming appointments in your own account. I cannot diagnose symptoms or confirm unconfigured schedules.");
        }
        return new Reply("I do not have a verified answer for that question. Please contact hospital staff for current policies, services, and clinical advice.");
    }

    private String ownUpcomingAppointments(long userId) throws SQLException {
        String sql = "SELECT a.starts_at,a.status,d.first_name,d.last_name FROM appointments a "
            + "JOIN patients p ON p.id=a.patient_id JOIN doctors d ON d.id=a.doctor_id "
            + "WHERE p.user_id=? AND a.starts_at>=NOW() AND a.status IN ('PENDING','CONFIRMED') "
            + "ORDER BY a.starts_at LIMIT 10";
        try (Connection c = Database.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                var rows = new java.util.ArrayList<String>();
                while (rs.next()) rows.add(rs.getTimestamp("starts_at") + " — " + rs.getString("status")
                    + " with Dr. " + rs.getString("first_name") + " " + rs.getString("last_name"));
                return rows.isEmpty() ? "I found no upcoming pending or confirmed appointments in your account." : String.join("\n", rows);
            }
        }
    }

    private String listDepartments() throws SQLException {
        String sql = "SELECT name FROM departments WHERE active=TRUE ORDER BY name";
        try (Connection c = Database.getConnection(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            var names = new java.util.ArrayList<String>();
            while (rs.next()) names.add(rs.getString("name"));
            return names.isEmpty() ? "No active departments are listed in the hospital directory." : "Configured departments: " + String.join(", ", names) + ".";
        }
    }

    private boolean containsAny(String text, String... terms) {
        for (String term : terms) if (text.contains(term)) return true;
        return false;
    }
}

