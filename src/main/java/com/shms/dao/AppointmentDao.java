package com.shms.dao;

import com.shms.util.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class AppointmentDao {
    public static final class DoctorOption {
        private final long id; private final String name, department, specialization;
        public DoctorOption(long id, String name, String department, String specialization) { this.id=id; this.name=name; this.department=department; this.specialization=specialization; }
        public long getId() { return id; } public String getName() { return name; }
        public String getDepartment() { return department; } public String getSpecialization() { return specialization; }
    }
    public static final class AppointmentRow {
        private final String doctor, department, status, reason; private final LocalDateTime startsAt;
        public AppointmentRow(String doctor, String department, LocalDateTime startsAt, String status, String reason) { this.doctor=doctor; this.department=department; this.startsAt=startsAt; this.status=status; this.reason=reason; }
        public String getDoctor() { return doctor; } public String getDepartment() { return department; }
        public LocalDateTime getStartsAt() { return startsAt; } public String getStatus() { return status; } public String getReason() { return reason; }
    }

    public List<DoctorOption> listActiveDoctors() throws SQLException {
        String sql = "SELECT d.id, CONCAT(d.first_name,' ',d.last_name) AS doctor_name, " +
                "COALESCE(dep.name,'General') AS department_name, d.specialization " +
                "FROM doctors d LEFT JOIN departments dep ON dep.id=d.department_id " +
                "WHERE d.active=TRUE ORDER BY dep.name,d.last_name,d.first_name";
        List<DoctorOption> rows = new ArrayList<>();
        try (Connection c = Database.getConnection(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) rows.add(new DoctorOption(rs.getLong("id"), rs.getString("doctor_name"), rs.getString("department_name"), rs.getString("specialization")));
        }
        return rows;
    }

    public List<AppointmentRow> listForPatientUser(long userId) throws SQLException {
        String sql = "SELECT CONCAT(d.first_name,' ',d.last_name) AS doctor_name, COALESCE(dep.name,'General') AS department_name, a.starts_at,a.status,a.reason " +
                "FROM appointments a JOIN patients p ON p.id=a.patient_id JOIN doctors d ON d.id=a.doctor_id " +
                "LEFT JOIN departments dep ON dep.id=d.department_id WHERE p.user_id=? ORDER BY a.starts_at DESC LIMIT 100";
        List<AppointmentRow> rows = new ArrayList<>();
        try (Connection c = Database.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) rows.add(new AppointmentRow(rs.getString("doctor_name"), rs.getString("department_name"), rs.getObject("starts_at", LocalDateTime.class), rs.getString("status"), rs.getString("reason")));
            }
        }
        return rows;
    }

    public void book(long userId, long doctorId, LocalDateTime startsAt, String reason) throws SQLException {
        LocalDateTime endsAt = startsAt.plusMinutes(30);
        String patientSql = "SELECT id FROM patients WHERE user_id=?";
        String doctorSql = "SELECT id FROM doctors WHERE id=? AND active=TRUE FOR UPDATE";
        String clashSql = "SELECT id FROM appointments WHERE doctor_id=? AND status IN ('PENDING','CONFIRMED') " +
                "AND starts_at < ? AND ends_at > ? LIMIT 1 FOR UPDATE";
        String insertSql = "INSERT INTO appointments(patient_id,doctor_id,starts_at,ends_at,status,reason) VALUES(?,?,?,?, 'PENDING',?)";
        try (Connection c = Database.getConnection()) {
            c.setAutoCommit(false);
            try {
                long patientId;
                try (PreparedStatement ps = c.prepareStatement(patientSql)) {
                    ps.setLong(1, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("Patient profile is missing");
                        patientId = rs.getLong(1);
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(doctorSql)) {
                    ps.setLong(1, doctorId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("Selected doctor is unavailable");
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(clashSql)) {
                    ps.setLong(1, doctorId);
                    ps.setObject(2, endsAt);
                    ps.setObject(3, startsAt);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) throw new SQLException("This doctor already has an appointment during that time. Choose another time.");
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, patientId);
                    ps.setLong(2, doctorId);
                    ps.setObject(3, startsAt);
                    ps.setObject(4, endsAt);
                    ps.setString(5, reason);
                    ps.executeUpdate();
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }
}
