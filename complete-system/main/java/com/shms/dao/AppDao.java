package com.shms.dao;

import com.shms.util.DatabaseUtil;
import com.shms.util.PasswordUtil;
import com.shms.validation.InputValidator;
import com.shms.service.AppointmentSlotPolicy;
import com.shms.service.DoctorRecommendationService;
import com.shms.service.TriageReviewStatus;
import com.shms.service.ConsultationInput;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class AppDao {
    private final DoctorRecommendationService recommendationService = new DoctorRecommendationService();
    private static final int APPOINTMENT_DURATION_MINUTES = 15;

    public Map<String, Long> adminStats() throws SQLException {
        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("patients", scalar("SELECT COUNT(*) FROM patients"));
        stats.put("doctors", scalar("SELECT COUNT(*) FROM doctors d JOIN users u ON u.user_id=d.user_id WHERE u.status='ACTIVE'"));
        stats.put("todayAppointments", scalar("SELECT COUNT(*) FROM appointments WHERE DATE(appointment_time)=CURRENT_DATE"));
        stats.put("freeBeds", scalar("SELECT COUNT(*) FROM beds WHERE status='FREE'"));
        stats.put("occupiedBeds", scalar("SELECT COUNT(*) FROM beds WHERE status='OCCUPIED'"));
        stats.put("maintenanceBeds", scalar("SELECT COUNT(*) FROM beds WHERE status='MAINTENANCE'"));
        return stats;
    }

    public long scalar(String sql, Object... params) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        }
    }

    public List<Map<String, Object>> query(String sql, Object... params) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            try (ResultSet rs = statement.executeQuery()) {
                List<Map<String, Object>> rows = new ArrayList<>();
                int count = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= count; i++) {
                        row.put(rs.getMetaData().getColumnLabel(i), rs.getObject(i));
                    }
                    rows.add(row);
                }
                return rows;
            }
        }
    }

    public int update(String sql, Object... params) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            return statement.executeUpdate();
        }
    }

    private int update(Connection connection, String sql, Object... params) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            return statement.executeUpdate();
        }
    }

    public long insert(String sql, Object... params) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(statement, params);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
                return 0;
            }
        }
    }

    public List<Map<String, Object>> departments() throws SQLException {
        return query("SELECT department_id, name, description, active FROM departments ORDER BY active DESC, name");
    }

    public List<Map<String, Object>> doctors() throws SQLException {
        return query("SELECT d.doctor_id, u.user_id, u.full_name, u.email, u.phone, u.status, d.specialization, d.qualification, d.availability_notes, dp.name AS department FROM doctors d JOIN users u ON u.user_id=d.user_id LEFT JOIN departments dp ON dp.department_id=d.department_id WHERE u.status IN ('ACTIVE','INACTIVE') ORDER BY u.status='ACTIVE' DESC, u.full_name");
    }

    public void deactivateDoctor(long userId) throws SQLException {
        if (userId <= 0) throw new IllegalArgumentException("Select a valid doctor account.");
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                int changed = update(connection,
                        "UPDATE users u JOIN doctors d ON d.user_id=u.user_id SET u.status='INACTIVE' WHERE u.user_id=? AND u.role='DOCTOR' AND u.status='ACTIVE'",
                        userId);
                if (changed == 0) throw new IllegalArgumentException("Active doctor account not found.");
                update(connection, "UPDATE doctors SET availability_notes='On Leave' WHERE user_id=?", userId);
                update(connection, "UPDATE appointments a JOIN doctors d ON d.doctor_id=a.doctor_id SET a.status='CANCELLED' WHERE d.user_id=? AND a.status IN ('PENDING','CONFIRMED','WAITLISTED')", userId);
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public void deleteInactiveDoctor(long userId) throws SQLException {
        if (userId <= 0) throw new IllegalArgumentException("Select a valid doctor account.");
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long doctorId;
                try (PreparedStatement doctor = connection.prepareStatement(
                        "SELECT d.doctor_id FROM doctors d JOIN users u ON u.user_id=d.user_id WHERE u.user_id=? AND u.role='DOCTOR' AND u.status='INACTIVE' FOR UPDATE")) {
                    doctor.setLong(1, userId);
                    try (ResultSet rs = doctor.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Only an inactive doctor account can be deleted.");
                        doctorId = rs.getLong(1);
                    }
                }

                if (hasReferencingRows(connection, "doctors", "doctor_id", doctorId, "doctors")) {
                    throw new IllegalArgumentException("This doctor has linked appointments or patient records. Keep the account inactive so the history stays connected.");
                }
                if (hasReferencingRows(connection, "users", "user_id", userId, "doctors", "doctor_password_otps")) {
                    throw new IllegalArgumentException("This doctor account has linked attendance or other history. Keep it inactive so those records stay connected.");
                }

                try (PreparedStatement deleteDoctor = connection.prepareStatement("DELETE FROM doctors WHERE doctor_id=? AND user_id=?")) {
                    deleteDoctor.setLong(1, doctorId);
                    deleteDoctor.setLong(2, userId);
                    if (deleteDoctor.executeUpdate() != 1) throw new IllegalArgumentException("Inactive doctor account not found.");
                }
                try (PreparedStatement deleteUser = connection.prepareStatement("DELETE FROM users WHERE user_id=? AND role='DOCTOR' AND status='INACTIVE'")) {
                    deleteUser.setLong(1, userId);
                    if (deleteUser.executeUpdate() != 1) throw new IllegalArgumentException("Only an inactive doctor account can be deleted.");
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                if (ex instanceof SQLException sql && sql.getErrorCode() == 1451) {
                    throw new IllegalArgumentException("This doctor has linked hospital records. Keep the account inactive so the history stays connected.");
                }
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    private boolean hasReferencingRows(Connection connection, String referencedTable, String referencedColumn,
                                       long value, String... ignoredTables) throws SQLException {
        java.util.Set<String> ignored = new java.util.HashSet<>(java.util.Arrays.asList(ignoredTables));
        List<String[]> references = new ArrayList<>();
        String sql = "SELECT k.TABLE_NAME,k.COLUMN_NAME,r.DELETE_RULE FROM information_schema.KEY_COLUMN_USAGE k "
                + "LEFT JOIN information_schema.REFERENTIAL_CONSTRAINTS r ON r.CONSTRAINT_SCHEMA=k.CONSTRAINT_SCHEMA "
                + "AND r.TABLE_NAME=k.TABLE_NAME AND r.CONSTRAINT_NAME=k.CONSTRAINT_NAME "
                + "WHERE k.TABLE_SCHEMA=DATABASE() AND k.REFERENCED_TABLE_NAME=? AND k.REFERENCED_COLUMN_NAME=?";
        try (PreparedStatement keys = connection.prepareStatement(sql)) {
            keys.setString(1, referencedTable);
            keys.setString(2, referencedColumn);
            try (ResultSet rs = keys.executeQuery()) {
                while (rs.next()) references.add(new String[]{rs.getString("TABLE_NAME"), rs.getString("COLUMN_NAME"), rs.getString("DELETE_RULE")});
            }
        }
        for (String[] reference : references) {
            if (ignored.contains(reference[0]) || "CASCADE".equalsIgnoreCase(reference[2])) continue;
            String table = reference[0].replace("`", "``");
            String column = reference[1].replace("`", "``");
            try (PreparedStatement exists = connection.prepareStatement("SELECT 1 FROM `" + table + "` WHERE `" + column + "`=? LIMIT 1")) {
                exists.setLong(1, value);
                try (ResultSet rs = exists.executeQuery()) { if (rs.next()) return true; }
            }
        }
        return false;
    }

    public List<Map<String, Object>> pendingDoctorApplications() throws SQLException {
        return query("SELECT d.doctor_id,u.user_id,u.full_name,u.email,u.phone,d.specialization,d.qualification,dp.name AS department,u.created_at "
                + "FROM doctors d JOIN users u ON u.user_id=d.user_id LEFT JOIN departments dp ON dp.department_id=d.department_id "
                + "WHERE u.role='DOCTOR' AND u.status='PENDING_APPROVAL' ORDER BY u.created_at");
    }

    public List<Map<String, Object>> adminAccounts() throws SQLException {
        return query("SELECT user_id,full_name,email,phone,created_at FROM users WHERE role='ADMIN' AND status='ACTIVE' ORDER BY full_name");
    }

    public boolean isActiveAdmin(long userId) throws SQLException {
        return scalar("SELECT COUNT(*) FROM users WHERE user_id=? AND role='ADMIN' AND status='ACTIVE'", userId) > 0;
    }

    public void createAdminAccount(String fullName, String email, String phone, String password) throws SQLException {
        if (fullName == null || fullName.isBlank() || fullName.length() > 120 || email == null || !email.contains("@") || email.length() > 160
                || password == null || password.length() < 12) {
            throw new IllegalArgumentException("Enter a valid name and email. Admin password must be at least 12 characters.");
        }
        try {
            update("INSERT INTO users(full_name,email,password_hash,role,phone,status) VALUES(?,?,?,'ADMIN',?,'ACTIVE')",
                    fullName.trim(), email.trim().toLowerCase(), PasswordUtil.hash(password), emptyToNull(phone));
        } catch (SQLException ex) {
            if (ex.getErrorCode() == 1062) throw new IllegalArgumentException("This email is already registered.");
            throw ex;
        }
    }

    public Map<String, Object> patientRecoveryContact(String phone) throws SQLException {
        if (phone == null || phone.isBlank() || phone.length() > 160) return null;
        List<Map<String, Object>> rows = query("SELECT u.user_id,u.phone FROM users u JOIN patients p ON p.user_id=u.user_id WHERE u.role='PATIENT' AND u.status='ACTIVE' AND u.phone=? LIMIT 1", phone.trim());
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> doctorRecoveryContact(String phone) throws SQLException {
        if (phone == null || phone.isBlank() || phone.length() > 160) return null;
        List<Map<String, Object>> rows = query("SELECT u.user_id,u.phone FROM users u JOIN doctors d ON d.user_id=u.user_id WHERE u.role='DOCTOR' AND u.status='ACTIVE' AND u.phone=? LIMIT 1", phone.trim());
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void storePatientPasswordOtp(long userId, String otpHash) throws SQLException {
        String sql = "INSERT INTO patient_password_otps(user_id,otp_hash,expires_at,last_sent_at,attempts,used_at) "
                + "VALUES(?,?,DATE_ADD(CURRENT_TIMESTAMP,INTERVAL 10 MINUTE),CURRENT_TIMESTAMP,0,NULL) "
                + "ON DUPLICATE KEY UPDATE "
                + "otp_hash=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),VALUES(otp_hash),otp_hash), "
                + "expires_at=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),DATE_ADD(CURRENT_TIMESTAMP,INTERVAL 10 MINUTE),expires_at), "
                + "last_sent_at=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),CURRENT_TIMESTAMP,last_sent_at), "
                + "attempts=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),0,attempts), "
                + "used_at=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),NULL,used_at)";
        int changed = update(sql, userId, otpHash);
        if (changed == 0) throw new IllegalArgumentException("Please wait one minute before requesting another code.");
    }

    public void invalidatePatientPasswordOtp(long userId) throws SQLException {
        update("UPDATE patient_password_otps SET expires_at=CURRENT_TIMESTAMP,used_at=CURRENT_TIMESTAMP WHERE user_id=? AND used_at IS NULL", userId);
    }

    public boolean verifyPatientRecoveryOtpAndUpdate(long userId, String otp, String newPasswordHash) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String otpHash = null;
                int attempts = 0;
                boolean usable = false;
                try (PreparedStatement statement = connection.prepareStatement("SELECT otp_hash,attempts,(used_at IS NULL AND expires_at>CURRENT_TIMESTAMP) AS usable FROM patient_password_otps WHERE user_id=? FOR UPDATE")) {
                    bind(statement, userId);
                    try (ResultSet rs = statement.executeQuery()) {
                        if (rs.next()) { otpHash = rs.getString("otp_hash"); attempts = rs.getInt("attempts"); usable = rs.getBoolean("usable"); }
                    }
                }
                if (!usable || attempts >= 5) { connection.commit(); return false; }
                if (otp == null || !PasswordUtil.matches(otp, otpHash)) {
                    update(connection, "UPDATE patient_password_otps SET attempts=attempts+1 WHERE user_id=?", userId);
                    connection.commit();
                    return false;
                }
                int changed = update(connection, "UPDATE users u JOIN patients p ON p.user_id=u.user_id SET u.password_hash=? WHERE u.user_id=? AND u.role='PATIENT' AND u.status='ACTIVE'", newPasswordHash, userId);
                if (changed != 1) throw new SQLException("Active patient account was not found.");
                update(connection, "UPDATE patient_password_otps SET used_at=CURRENT_TIMESTAMP WHERE user_id=?", userId);
                connection.commit();
                return true;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public void storeDoctorPasswordOtp(long userId, String otpHash) throws SQLException {
        String sql = "INSERT INTO doctor_password_otps(user_id,otp_hash,expires_at,last_sent_at,attempts,used_at) "
                + "VALUES(?,?,DATE_ADD(CURRENT_TIMESTAMP,INTERVAL 10 MINUTE),CURRENT_TIMESTAMP,0,NULL) "
                + "ON DUPLICATE KEY UPDATE "
                + "otp_hash=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),VALUES(otp_hash),otp_hash), "
                + "expires_at=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),DATE_ADD(CURRENT_TIMESTAMP,INTERVAL 10 MINUTE),expires_at), "
                + "last_sent_at=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),CURRENT_TIMESTAMP,last_sent_at), "
                + "attempts=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),0,attempts), "
                + "used_at=IF(last_sent_at<=DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 60 SECOND),NULL,used_at)";
        int changed = update(sql, userId, otpHash);
        if (changed == 0) throw new IllegalArgumentException("Please wait one minute before requesting another OTP.");
    }

    public void invalidateDoctorPasswordOtp(long userId) throws SQLException {
        update("UPDATE doctor_password_otps SET expires_at=CURRENT_TIMESTAMP,used_at=CURRENT_TIMESTAMP WHERE user_id=? AND used_at IS NULL", userId);
    }

    public boolean verifyDoctorPasswordOtpAndUpdate(long userId, String otp, String newPasswordHash) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String otpHash = null;
                int attempts = 0;
                boolean usable = false;
                try (PreparedStatement statement = connection.prepareStatement("SELECT otp_hash,attempts,(used_at IS NULL AND expires_at>CURRENT_TIMESTAMP) AS usable FROM doctor_password_otps WHERE user_id=? FOR UPDATE")) {
                    bind(statement, userId);
                    try (ResultSet rs = statement.executeQuery()) {
                        if (rs.next()) { otpHash = rs.getString("otp_hash"); attempts = rs.getInt("attempts"); usable = rs.getBoolean("usable"); }
                    }
                }
                if (!usable || attempts >= 5) { connection.commit(); return false; }
                if (otp == null || !PasswordUtil.matches(otp, otpHash)) {
                    update(connection, "UPDATE doctor_password_otps SET attempts=attempts+1 WHERE user_id=?", userId);
                    connection.commit();
                    return false;
                }
                int changed = update(connection, "UPDATE users SET password_hash=?,must_change_password=FALSE WHERE user_id=? AND role='DOCTOR' AND status='ACTIVE'", newPasswordHash, userId);
                if (changed != 1) throw new SQLException("Active doctor account was not found.");
                update(connection, "UPDATE doctor_password_otps SET used_at=CURRENT_TIMESTAMP WHERE user_id=?", userId);
                connection.commit();
                return true;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public void createPendingDoctor(String fullName, String email, String phone, String password, long departmentId,
                                    String newDepartmentName, String specialization, String qualification) throws SQLException {
        phone = normalizeDoctorRegistrationPhone(phone);
        if (newDepartmentName != null && (newDepartmentName.isBlank() || newDepartmentName.trim().length() > 100)) {
            throw new IllegalArgumentException("Enter a department name using up to 100 characters.");
        }
        if (fullName == null || fullName.isBlank() || fullName.length() > 120 || email == null || !email.contains("@") || email.length() > 160
                || phone == null
                || password == null || password.length() < 8 || specialization == null || specialization.isBlank() || specialization.length() > 120
                || qualification != null && qualification.length() > 120) {
            throw new IllegalArgumentException("Enter valid details and a phone number with up to 20 digits. Password must be at least 8 characters and specialization is required.");
        }
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long selectedDepartmentId = departmentId;
                if (newDepartmentName != null) {
                    String cleanDepartmentName = newDepartmentName.trim();
                    try (PreparedStatement department = connection.prepareStatement(
                            "INSERT INTO departments(name,description,active) VALUES(?,NULL,TRUE) ON DUPLICATE KEY UPDATE department_id=LAST_INSERT_ID(department_id)")) {
                        department.setString(1, cleanDepartmentName);
                        department.executeUpdate();
                    }
                    try (PreparedStatement department = connection.prepareStatement("SELECT department_id FROM departments WHERE name=?")) {
                        department.setString(1, cleanDepartmentName);
                        try (ResultSet result = department.executeQuery()) {
                            if (!result.next()) throw new SQLException("Department was not available after insert.");
                            selectedDepartmentId = result.getLong("department_id");
                        }
                    }
                }
                long userId;
                try (PreparedStatement user = connection.prepareStatement("INSERT INTO users(full_name,email,password_hash,role,phone,status) VALUES(?,?,?,?,?,'PENDING_APPROVAL')", Statement.RETURN_GENERATED_KEYS)) {
                    bind(user, fullName.trim(), email.trim().toLowerCase(), PasswordUtil.hash(password), "DOCTOR", emptyToNull(phone));
                    user.executeUpdate();
                    try (ResultSet keys = user.getGeneratedKeys()) { if (!keys.next()) throw new SQLException("User id was not generated."); userId = keys.getLong(1); }
                }
                try (PreparedStatement doctor = connection.prepareStatement("INSERT INTO doctors(user_id,department_id,specialization,qualification,availability_notes) VALUES(?,?,?,?,?)")) {
                    bind(doctor, userId, selectedDepartmentId <= 0 ? null : selectedDepartmentId, specialization.trim(), emptyToNull(qualification), "Present");
                    doctor.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public void approveDoctorAccount(long userId) throws SQLException {
        int changed = update("UPDATE users SET status='ACTIVE',must_change_password=FALSE WHERE user_id=? AND role='DOCTOR' AND status='PENDING_APPROVAL'", userId);
        if (changed == 0) throw new IllegalArgumentException("This doctor application is no longer pending.");
    }

    public List<Map<String, Object>> patients() throws SQLException {
        return query("SELECT p.patient_id, u.user_id, u.full_name, u.email, u.phone, u.status, p.date_of_birth, p.gender, p.blood_group, p.address, p.emergency_contact FROM patients p JOIN users u ON u.user_id=p.user_id ORDER BY u.full_name");
    }

    public List<Map<String, Object>> appointments() throws SQLException {
        return query("SELECT a.appointment_id, a.appointment_time, a.reason, a.status, pu.full_name AS patient_name, du.full_name AS doctor_name, dep.name AS department FROM appointments a JOIN patients p ON p.patient_id=a.patient_id JOIN users pu ON pu.user_id=p.user_id JOIN doctors d ON d.doctor_id=a.doctor_id JOIN users du ON du.user_id=d.user_id LEFT JOIN departments dep ON dep.department_id=d.department_id ORDER BY a.appointment_time DESC");
    }

    public List<Map<String, Object>> beds() throws SQLException {
        return query("SELECT b.bed_id, b.bed_number, b.ward, b.bed_type, b.status, b.last_updated, d.name AS department, u.full_name AS patient_name FROM beds b LEFT JOIN departments d ON d.department_id=b.department_id LEFT JOIN admissions ad ON ad.bed_id=b.bed_id AND ad.status='ACTIVE' LEFT JOIN patients p ON p.patient_id=ad.patient_id LEFT JOIN users u ON u.user_id=p.user_id ORDER BY b.ward, b.bed_number");
    }

    public List<Map<String, Object>> reportsForPatient(long patientId) throws SQLException {
        return query("SELECT report_id, file_name, content_type, file_size, analysis_summary, uploaded_at FROM medical_reports WHERE patient_id=? ORDER BY uploaded_at DESC", patientId);
    }

    public String deleteReportForPatient(long reportId, long patientId) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String storedFileName;
                try (PreparedStatement select = connection.prepareStatement(
                        "SELECT stored_file_name FROM medical_reports WHERE report_id=? AND patient_id=? FOR UPDATE")) {
                    bind(select, reportId, patientId);
                    try (ResultSet rs = select.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Report not found in your account.");
                        storedFileName = rs.getString("stored_file_name");
                    }
                }
                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM medical_reports WHERE report_id=? AND patient_id=?")) {
                    bind(delete, reportId, patientId);
                    if (delete.executeUpdate() == 0) throw new IllegalArgumentException("Report not found in your account.");
                }
                connection.commit();
                return storedFileName;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public List<Map<String, Object>> reportsForDoctor(long userId) throws SQLException {
        return query("SELECT DISTINCT r.report_id,r.file_name,r.content_type,r.file_size,r.analysis_summary,r.uploaded_at,pu.full_name AS patient_name "
                + "FROM medical_reports r JOIN patients p ON p.patient_id=r.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "JOIN appointments a ON a.patient_id=p.patient_id JOIN doctors d ON d.doctor_id=a.doctor_id "
                + "WHERE d.user_id=? ORDER BY r.uploaded_at DESC", userId);
    }

    public void updateReportForDoctor(long reportId, long userId, String fileName, String analysisSummary) throws SQLException {
        if (fileName == null || fileName.isBlank() || fileName.trim().length() > 255) {
            throw new IllegalArgumentException("Report name is required and must be 255 characters or fewer.");
        }
        if (analysisSummary != null && analysisSummary.length() > 5000) {
            throw new IllegalArgumentException("Report notes must be 5000 characters or fewer.");
        }
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long patientId;
                String selectSql = "SELECT r.patient_id FROM medical_reports r WHERE r.report_id=? AND EXISTS "
                        + "(SELECT 1 FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id "
                        + "WHERE a.patient_id=r.patient_id AND d.user_id=?) FOR UPDATE";
                try (PreparedStatement select = connection.prepareStatement(selectSql)) {
                    bind(select, reportId, userId);
                    try (ResultSet rs = select.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Report not found or not assigned to you.");
                        patientId = rs.getLong("patient_id");
                    }
                }
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE medical_reports SET file_name=?, analysis_summary=? WHERE report_id=? AND patient_id=?")) {
                    bind(update, fileName.trim(), analysisSummary == null ? "" : analysisSummary.trim(), reportId, patientId);
                    if (update.executeUpdate() == 0) throw new IllegalArgumentException("Report could not be updated.");
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public String deleteReportForDoctor(long reportId, long userId) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long patientId;
                String storedFileName;
                String selectSql = "SELECT r.patient_id,r.stored_file_name FROM medical_reports r "
                        + "JOIN patients p ON p.patient_id=r.patient_id WHERE r.report_id=? AND EXISTS "
                        + "(SELECT 1 FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id "
                        + "WHERE a.patient_id=p.patient_id AND d.user_id=?) FOR UPDATE";
                try (PreparedStatement select = connection.prepareStatement(selectSql)) {
                    bind(select, reportId, userId);
                    try (ResultSet rs = select.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Report not found or not assigned to you.");
                        patientId = rs.getLong("patient_id");
                        storedFileName = rs.getString("stored_file_name");
                    }
                }
                try (PreparedStatement delete = connection.prepareStatement("DELETE FROM medical_reports WHERE report_id=? AND patient_id=?")) {
                    bind(delete, reportId, patientId);
                    if (delete.executeUpdate() == 0) throw new IllegalArgumentException("Report not found.");
                }
                connection.commit();
                return storedFileName;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public Map<String, Object> reportForUser(long reportId, long userId, String role) throws SQLException {
        String sql = "SELECT r.report_id,r.patient_id,r.file_name,r.stored_file_name,r.content_type,r.file_size "
                + "FROM medical_reports r JOIN patients p ON p.patient_id=r.patient_id "
                + "WHERE r.report_id=? AND (p.user_id=? OR ?='ADMIN' OR (?='DOCTOR' AND EXISTS "
                + "(SELECT 1 FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id "
                + "WHERE a.patient_id=p.patient_id AND d.user_id=?)))";
        List<Map<String, Object>> rows = query(sql, reportId, userId, role, role, userId);
        return rows.isEmpty() ? new LinkedHashMap<>() : rows.get(0);
    }

    public List<Map<String, Object>> recordsForPatient(long patientId) throws SQLException {
        return query("SELECT mr.record_id,mr.diagnosis,mr.treatment_notes,mr.created_at,u.full_name AS doctor_name,d.specialization,a.appointment_time,a.status AS appointment_status,a.reason appointment_reason,"
                + "pu.full_name patient_name,p.date_of_birth,p.gender,p.blood_group,"
                + "(SELECT GROUP_CONCAT(pr.notes SEPARATOR '\\n') FROM prescriptions pr WHERE pr.record_id=mr.record_id AND pr.deleted_at IS NULL) prescription_notes,"
                + "(SELECT GROUP_CONCAT(CONCAT_WS(' | ',pi.medicine_name,pi.dosage,pi.frequency,pi.duration,pi.instructions) SEPARATOR '\\n') FROM prescriptions pr JOIN prescription_items pi ON pi.prescription_id=pr.prescription_id WHERE pr.record_id=mr.record_id AND pr.deleted_at IS NULL) prescription_items "
                + "FROM medical_records mr JOIN patients p ON p.patient_id=mr.patient_id JOIN users pu ON pu.user_id=p.user_id JOIN doctors d ON d.doctor_id=mr.doctor_id JOIN users u ON u.user_id=d.user_id LEFT JOIN appointments a ON a.appointment_id=mr.appointment_id "
                + "WHERE mr.patient_id=? AND mr.deleted_at IS NULL ORDER BY mr.created_at DESC", patientId);
    }

    public List<Map<String, Object>> prescriptionsForPatient(long patientId) throws SQLException {
        return query("SELECT pr.prescription_id,pr.notes,pr.created_at,mr.diagnosis,u.full_name AS doctor_name,"
                + "GROUP_CONCAT(CONCAT(pi.medicine_name,' — ',pi.dosage,' — ',pi.frequency,' — ',pi.duration,IFNULL(CONCAT(' — ',pi.instructions),'')) SEPARATOR '\\n') AS items "
                + "FROM prescriptions pr JOIN medical_records mr ON mr.record_id=pr.record_id JOIN doctors d ON d.doctor_id=mr.doctor_id JOIN users u ON u.user_id=d.user_id "
                + "LEFT JOIN prescription_items pi ON pi.prescription_id=pr.prescription_id WHERE mr.patient_id=? AND mr.deleted_at IS NULL AND pr.deleted_at IS NULL GROUP BY pr.prescription_id ORDER BY pr.created_at DESC", patientId);
    }

    public List<Map<String, Object>> appointmentsForPatient(long userId) throws SQLException {
        return query("SELECT a.appointment_id, a.appointment_time, a.reason, a.status, u.full_name AS doctor_name, d.specialization,(SELECT cr.status FROM appointment_cancellation_requests cr WHERE cr.appointment_id=a.appointment_id ORDER BY cr.request_id DESC LIMIT 1) cancellation_request_status FROM appointments a JOIN patients p ON p.patient_id=a.patient_id JOIN doctors doc ON doc.doctor_id=a.doctor_id JOIN users u ON u.user_id=doc.user_id JOIN doctors d ON d.doctor_id=a.doctor_id WHERE p.user_id=? ORDER BY a.appointment_time DESC", userId);
    }

    public void requestAppointmentCancellation(long userId,long appointmentId,String reason)throws SQLException {
        if(reason!=null&&reason.length()>500)throw new IllegalArgumentException("Cancellation reason must be 500 characters or fewer.");
        try(Connection c=DatabaseUtil.getConnection()){c.setAutoCommit(false);try{
            long patientId; try(PreparedStatement p=c.prepareStatement("SELECT patient_id FROM patients WHERE user_id=? FOR UPDATE")){p.setLong(1,userId);try(ResultSet r=p.executeQuery()){if(!r.next())throw new IllegalArgumentException("Patient profile not found.");patientId=r.getLong(1);}}
            try(PreparedStatement p=c.prepareStatement("SELECT status,appointment_time FROM appointments WHERE appointment_id=? AND patient_id=? FOR UPDATE")){p.setLong(1,appointmentId);p.setLong(2,patientId);try(ResultSet r=p.executeQuery()){if(!r.next()||!Set.of("PENDING","CONFIRMED","WAITLISTED").contains(r.getString("status"))||!r.getTimestamp("appointment_time").toLocalDateTime().isAfter(LocalDateTime.now()))throw new IllegalArgumentException("Only your upcoming booked appointments can be submitted for cancellation.");}}
            try(PreparedStatement p=c.prepareStatement("INSERT INTO appointment_cancellation_requests(appointment_id,patient_id,reason) VALUES(?,?,?)")){p.setLong(1,appointmentId);p.setLong(2,patientId);p.setString(3,emptyToNull(reason));p.executeUpdate();} c.commit();
        }catch(SQLException|RuntimeException e){c.rollback();if(e instanceof SQLException se&&se.getErrorCode()==1062)throw new IllegalArgumentException("A cancellation request is already pending for this appointment.");throw e;}finally{c.setAutoCommit(true);}}
    }

    public List<Map<String,Object>> pendingCancellationRequests()throws SQLException{return query("SELECT cr.request_id,cr.appointment_id,cr.patient_id,cr.reason,cr.requested_at,pu.full_name patient_name,du.full_name doctor_name,a.appointment_time FROM appointment_cancellation_requests cr JOIN appointments a ON a.appointment_id=cr.appointment_id JOIN patients p ON p.patient_id=cr.patient_id JOIN users pu ON pu.user_id=p.user_id JOIN doctors d ON d.doctor_id=a.doctor_id JOIN users du ON du.user_id=d.user_id WHERE cr.status='PENDING' ORDER BY cr.requested_at");}

    public Map<String,Object> cancellationEmailDetails(long requestId)throws SQLException{return query("SELECT a.appointment_time,pu.full_name patient_name,pu.email patient_email,du.full_name doctor_name FROM appointment_cancellation_requests cr JOIN appointments a ON a.appointment_id=cr.appointment_id JOIN patients p ON p.patient_id=cr.patient_id JOIN users pu ON pu.user_id=p.user_id JOIN doctors d ON d.doctor_id=a.doctor_id JOIN users du ON du.user_id=d.user_id WHERE cr.request_id=?",requestId).stream().findFirst().orElse(null);}

    public void reviewCancellationRequest(long adminId,long requestId,boolean approve,String rejectionReason)throws SQLException{
        if(rejectionReason!=null&&rejectionReason.length()>500)throw new IllegalArgumentException("Decision reason must be 500 characters or fewer.");
        try(Connection c=DatabaseUtil.getConnection()){c.setAutoCommit(false);try{
            long appointmentId;String apptStatus;LocalDateTime at;
            try(PreparedStatement p=c.prepareStatement("SELECT cr.appointment_id,cr.status request_status,a.status appointment_status,a.appointment_time FROM appointment_cancellation_requests cr JOIN appointments a ON a.appointment_id=cr.appointment_id WHERE cr.request_id=? FOR UPDATE")){p.setLong(1,requestId);try(ResultSet r=p.executeQuery()){if(!r.next()||!"PENDING".equals(r.getString("request_status")))throw new IllegalArgumentException("Cancellation request is no longer pending.");appointmentId=r.getLong(1);apptStatus=r.getString("appointment_status");at=r.getObject("appointment_time",LocalDateTime.class);}}
            if(!Set.of("PENDING","CONFIRMED","WAITLISTED").contains(apptStatus)||!at.isAfter(LocalDateTime.now()))throw new IllegalArgumentException("This appointment can no longer be cancelled through approval.");
            if(approve)update(c,"UPDATE appointments SET status='CANCELLED' WHERE appointment_id=?",appointmentId);
            update(c,"UPDATE appointment_cancellation_requests SET status=?,reviewed_by=?,reviewed_at=CURRENT_TIMESTAMP,rejection_reason=? WHERE request_id=? AND status='PENDING'",approve?"APPROVED":"REJECTED",adminId,approve?null:emptyToNull(rejectionReason),requestId);
            c.commit();
        }catch(SQLException|RuntimeException e){c.rollback();throw e;}finally{c.setAutoCommit(true);}}
    }

    public List<Map<String, Object>> appointmentsForDoctor(long userId) throws SQLException {
        return query("SELECT a.appointment_id, a.appointment_time, a.reason, a.status, pu.full_name AS patient_name, p.patient_id "
                + "FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id JOIN patients p ON p.patient_id=a.patient_id JOIN users pu ON pu.user_id=p.user_id WHERE d.user_id=? ORDER BY a.appointment_time ASC, a.created_at ASC, a.appointment_id ASC", userId);
    }

    public Map<String, Object> appointmentEmailDetails(long appointmentId) throws SQLException {
        return query("SELECT a.appointment_time,a.status appointment_status,pu.full_name patient_name,pu.email patient_email,du.full_name doctor_name "
                + "FROM appointments a JOIN patients p ON p.patient_id=a.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "JOIN doctors d ON d.doctor_id=a.doctor_id JOIN users du ON du.user_id=d.user_id WHERE a.appointment_id=?", appointmentId)
                .stream().findFirst().orElse(null);
    }

    public List<Map<String, Object>> upcomingAppointmentsForDoctor(long userId) throws SQLException {
        return query("SELECT a.appointment_id,a.appointment_time,pu.full_name patient_name,pu.email patient_email,du.full_name doctor_name "
                + "FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id JOIN patients p ON p.patient_id=a.patient_id "
                + "JOIN users pu ON pu.user_id=p.user_id JOIN users du ON du.user_id=d.user_id "
                + "WHERE d.user_id=? AND a.appointment_time>NOW() AND a.status IN ('PENDING','CONFIRMED','WAITLISTED') ORDER BY a.appointment_time", userId);
    }

    public Map<String, Object> medicalRecordEmailDetails(long appointmentId) throws SQLException {
        return query("SELECT a.appointment_time,a.reason appointment_reason,pu.full_name patient_name,pu.email patient_email,p.date_of_birth,p.gender,p.blood_group,du.full_name doctor_name,d.specialization,mr.created_at,"
                + "mr.diagnosis,mr.treatment_notes,pr.notes prescription_notes,"
                + "(SELECT GROUP_CONCAT(CONCAT_WS(' | ',pi.medicine_name,pi.dosage,pi.frequency,pi.duration,pi.instructions) SEPARATOR '\\n') "
                + "FROM prescriptions px JOIN prescription_items pi ON pi.prescription_id=px.prescription_id "
                + "WHERE px.record_id=mr.record_id AND px.deleted_at IS NULL) prescription_items "
                + "FROM medical_records mr JOIN appointments a ON a.appointment_id=mr.appointment_id "
                + "JOIN patients p ON p.patient_id=mr.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "JOIN doctors d ON d.doctor_id=mr.doctor_id JOIN users du ON du.user_id=d.user_id "
                + "LEFT JOIN prescriptions pr ON pr.record_id=mr.record_id AND pr.deleted_at IS NULL "
                + "WHERE mr.appointment_id=? AND mr.deleted_at IS NULL ORDER BY mr.record_id DESC LIMIT 1", appointmentId)
                .stream().findFirst().orElse(null);
    }

    public Map<String, Object> medicalRecordEmailDetailsByRecord(long recordId, long doctorUserId) throws SQLException {
        return query("SELECT mr.appointment_id,a.appointment_time,a.reason appointment_reason,pu.full_name patient_name,pu.email patient_email,p.date_of_birth,p.gender,p.blood_group,du.full_name doctor_name,d.specialization,mr.created_at,"
                + "mr.diagnosis,mr.treatment_notes,pr.notes prescription_notes,"
                + "(SELECT GROUP_CONCAT(CONCAT_WS(' | ',pi.medicine_name,pi.dosage,pi.frequency,pi.duration,pi.instructions) SEPARATOR '\\n') "
                + "FROM prescriptions px JOIN prescription_items pi ON pi.prescription_id=px.prescription_id "
                + "WHERE px.record_id=mr.record_id AND px.deleted_at IS NULL) prescription_items "
                + "FROM medical_records mr LEFT JOIN appointments a ON a.appointment_id=mr.appointment_id "
                + "JOIN patients p ON p.patient_id=mr.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "JOIN doctors d ON d.doctor_id=mr.doctor_id JOIN users du ON du.user_id=d.user_id "
                + "LEFT JOIN prescriptions pr ON pr.record_id=mr.record_id AND pr.deleted_at IS NULL "
                + "WHERE mr.record_id=? AND d.user_id=? AND mr.deleted_at IS NULL ORDER BY pr.created_at DESC LIMIT 1", recordId, doctorUserId)
                .stream().findFirst().orElse(null);
    }

    public Map<String, Object> medicalRecordEmailDetailsByPrescription(long prescriptionId, long doctorUserId) throws SQLException {
        return query("SELECT mr.appointment_id,a.appointment_time,a.reason appointment_reason,pu.full_name patient_name,pu.email patient_email,p.date_of_birth,p.gender,p.blood_group,du.full_name doctor_name,d.specialization,mr.created_at,"
                + "mr.diagnosis,mr.treatment_notes,pr.notes prescription_notes,"
                + "(SELECT GROUP_CONCAT(CONCAT_WS(' | ',pi.medicine_name,pi.dosage,pi.frequency,pi.duration,pi.instructions) SEPARATOR '\\n') "
                + "FROM prescriptions px JOIN prescription_items pi ON pi.prescription_id=px.prescription_id "
                + "WHERE px.record_id=mr.record_id AND px.deleted_at IS NULL) prescription_items "
                + "FROM prescriptions pr JOIN medical_records mr ON mr.record_id=pr.record_id LEFT JOIN appointments a ON a.appointment_id=mr.appointment_id "
                + "JOIN patients p ON p.patient_id=mr.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "JOIN doctors d ON d.doctor_id=mr.doctor_id JOIN users du ON du.user_id=d.user_id "
                + "WHERE pr.prescription_id=? AND d.user_id=? AND pr.deleted_at IS NULL AND mr.deleted_at IS NULL", prescriptionId, doctorUserId)
                .stream().findFirst().orElse(null);
    }

    public List<Map<String, Object>> appointmentsDueForReminder() throws SQLException {
        return query("SELECT a.appointment_id,a.appointment_time,pu.full_name patient_name,pu.email patient_email,du.full_name doctor_name "
                + "FROM appointments a JOIN patients p ON p.patient_id=a.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "JOIN doctors d ON d.doctor_id=a.doctor_id JOIN users du ON du.user_id=d.user_id "
                + "WHERE a.appointment_time BETWEEN DATE_ADD(NOW(),INTERVAL '23:50' HOUR_MINUTE) AND DATE_ADD(NOW(),INTERVAL '24:10' HOUR_MINUTE) "
                + "AND a.status IN ('PENDING','CONFIRMED') ORDER BY a.appointment_time");
    }

    public List<Map<String, Object>> appointmentExportRows() throws SQLException {
        return query("SELECT a.appointment_id, a.appointment_time, p.patient_id, pu.full_name AS patient_name, pu.email AS patient_email, pu.phone AS patient_phone, du.full_name AS doctor_name, dep.name AS department, a.reason, a.status "
                + "FROM appointments a JOIN patients p ON p.patient_id=a.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "JOIN doctors d ON d.doctor_id=a.doctor_id JOIN users du ON du.user_id=d.user_id LEFT JOIN departments dep ON dep.department_id=d.department_id "
                + "ORDER BY a.appointment_time DESC, a.appointment_id DESC");
    }

    public List<Map<String, Object>> appointmentExportRowsForDoctor(long doctorUserId) throws SQLException {
        return query("SELECT a.appointment_id, a.appointment_time, p.patient_id, pu.full_name AS patient_name, pu.email AS patient_email, pu.phone AS patient_phone, du.full_name AS doctor_name, dep.name AS department, a.reason, a.status "
                + "FROM appointments a JOIN patients p ON p.patient_id=a.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "JOIN doctors d ON d.doctor_id=a.doctor_id JOIN users du ON du.user_id=d.user_id LEFT JOIN departments dep ON dep.department_id=d.department_id "
                + "WHERE d.user_id=? ORDER BY a.appointment_time DESC, a.appointment_id DESC", doctorUserId);
    }

    public List<Map<String, Object>> admissionsForPatient(long userId) throws SQLException {
        return query("SELECT ad.admission_id, ad.admitted_at, b.bed_number, b.ward, b.bed_type, d.name AS department "
                + "FROM admissions ad JOIN patients p ON p.patient_id=ad.patient_id JOIN beds b ON b.bed_id=ad.bed_id "
                + "LEFT JOIN departments d ON d.department_id=b.department_id WHERE p.user_id=? AND ad.status='ACTIVE' ORDER BY ad.admitted_at DESC", userId);
    }

    public List<Map<String, Object>> patientsForDoctor(long userId) throws SQLException {
        return query("SELECT DISTINCT p.patient_id, u.full_name, u.email, u.phone, p.blood_group FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id JOIN patients p ON p.patient_id=a.patient_id JOIN users u ON u.user_id=p.user_id WHERE d.user_id=? ORDER BY u.full_name", userId);
    }

    public Map<String, Object> patientByUser(long userId) throws SQLException {
        List<Map<String, Object>> rows = query("SELECT p.*, u.full_name, u.email, u.phone FROM patients p JOIN users u ON u.user_id=p.user_id WHERE p.user_id=?", userId);
        return rows.isEmpty() ? new LinkedHashMap<>() : rows.get(0);
    }

    public long patientIdByUser(long userId) throws SQLException {
        return scalar("SELECT patient_id FROM patients WHERE user_id=?", userId);
    }

    public long doctorIdByUser(long userId) throws SQLException {
        return scalar("SELECT doctor_id FROM doctors WHERE user_id=?", userId);
    }

    public String doctorAvailabilityForUser(long userId) throws SQLException {
        List<Map<String, Object>> rows = query("SELECT d.availability_notes FROM doctors d JOIN users u ON u.user_id=d.user_id WHERE u.user_id=? AND u.role='DOCTOR'", userId);
        if (rows.isEmpty() || rows.get(0).get("availability_notes") == null) return "Not set";
        return String.valueOf(rows.get(0).get("availability_notes"));
    }

    public void setDoctorAvailability(long userId, String availability) throws SQLException {
        if (!"Present".equals(availability) && !"On Leave".equals(availability)) {
            throw new IllegalArgumentException("Choose Present or On Leave.");
        }
        int changed = update("UPDATE doctors d JOIN users u ON u.user_id=d.user_id SET d.availability_notes=? WHERE u.user_id=? AND u.role='DOCTOR'", availability, userId);
        if (changed == 0) throw new IllegalArgumentException("Doctor profile not found.");
    }

    public void addDepartment(String name, String description) throws SQLException {
        if (name == null || name.isBlank() || name.length() > 100 || (description != null && description.length() > 4000)) {
            throw new IllegalArgumentException("Enter a department name (up to 100 characters) and a description up to 4000 characters.");
        }
        insert("INSERT INTO departments(name, description, active) VALUES(?,?,TRUE) ON DUPLICATE KEY UPDATE description=VALUES(description), active=TRUE", name, description);
    }

    public void createPatient(String fullName, String email, String phone, String password, String bloodGroup, String address) throws SQLException {
        if (address != null && address.length() > 255) {
            throw new IllegalArgumentException("Patient address must be 255 characters or fewer.");
        }
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long userId;
                try (PreparedStatement user = connection.prepareStatement("INSERT INTO users(full_name, email, password_hash, role, phone) VALUES(?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
                    bind(user, fullName, email.toLowerCase(), PasswordUtil.hash(password), "PATIENT", phone);
                    user.executeUpdate();
                    try (ResultSet keys = user.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("User id was not generated.");
                        }
                        userId = keys.getLong(1);
                    }
                }
                try (PreparedStatement patient = connection.prepareStatement("INSERT INTO patients(user_id, blood_group, address) VALUES(?,?,?)")) {
                    bind(patient, userId, emptyToNull(bloodGroup), emptyToNull(address));
                    patient.executeUpdate();
                }
                connection.commit();
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public void updatePatient(long patientId, String fullName, String email, String phone, String bloodGroup,
                              String dob, String gender, String address, String emergencyContact) throws SQLException {
        if (patientId <= 0 || fullName == null || fullName.isBlank() || fullName.length() > 120
                || email == null || email.isBlank() || email.length() > 160
                || (phone != null && phone.length() > 20) || (bloodGroup != null && bloodGroup.length() > 5)
                || (address != null && address.length() > 255) || (emergencyContact != null && emergencyContact.length() > 120)) {
            throw new IllegalArgumentException("Check patient name, email, phone, blood group, address, and emergency contact lengths.");
        }
        update("UPDATE users u JOIN patients p ON p.user_id=u.user_id SET u.full_name=?,u.email=?,u.phone=?,p.blood_group=?,p.date_of_birth=?,p.gender=?,p.address=?,p.emergency_contact=? WHERE p.patient_id=? AND u.role='PATIENT'",
                fullName.trim(), email.trim().toLowerCase(), emptyToNull(phone), emptyToNull(bloodGroup), emptyToNull(dob), emptyToNull(gender), emptyToNull(address), emptyToNull(emergencyContact), patientId);
    }

    public void deactivatePatient(long patientId) throws SQLException {
        if (patientId <= 0) throw new IllegalArgumentException("Select a valid patient.");
        int changed = update("UPDATE users u JOIN patients p ON p.user_id=u.user_id SET u.status='INACTIVE' WHERE p.patient_id=? AND u.role='PATIENT'", patientId);
        if (changed == 0) throw new IllegalArgumentException("Patient not found.");
    }

    public void deleteAppointment(long appointmentId) throws SQLException {
        deleteAppointmentInternal(appointmentId, null);
    }

    public void deleteAppointmentForDoctor(long doctorUserId, long appointmentId) throws SQLException {
        if (doctorUserId <= 0) throw new IllegalArgumentException("Doctor account is not valid.");
        deleteAppointmentInternal(appointmentId, doctorUserId);
    }

    private void deleteAppointmentInternal(long appointmentId, Long doctorUserId) throws SQLException {
        if (appointmentId <= 0) throw new IllegalArgumentException("Select a valid appointment.");
        long doctorId;
        LocalDateTime appointmentTime;
        String priorStatus;
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String appointmentSql = "SELECT a.doctor_id, a.appointment_time, a.status FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id WHERE a.appointment_id=?";
                if (doctorUserId != null) appointmentSql += " AND d.user_id=?";
                appointmentSql += " FOR UPDATE";
                try (PreparedStatement appointment = connection.prepareStatement(appointmentSql)) {
                    if (doctorUserId == null) bind(appointment, appointmentId);
                    else bind(appointment, appointmentId, doctorUserId);
                    try (ResultSet rs = appointment.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Appointment not found or not assigned to you.");
                        doctorId = rs.getLong("doctor_id");
                        appointmentTime = rs.getObject("appointment_time", LocalDateTime.class);
                        priorStatus = rs.getString("status");
                    }
                }
                // Keep clinical records and prescriptions; only unlink their optional appointment reference.
                try (PreparedStatement records = connection.prepareStatement(
                        "UPDATE medical_records SET appointment_id=NULL WHERE appointment_id=?")) {
                    bind(records, appointmentId);
                    records.executeUpdate();
                }
                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM appointments WHERE appointment_id=?")) {
                    bind(delete, appointmentId);
                    if (delete.executeUpdate() != 1) throw new IllegalArgumentException("Appointment could not be deleted.");
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
        if (java.util.Set.of("PENDING", "CONFIRMED").contains(priorStatus)) {
            promoteNextWaitlistedAppointment(doctorId, appointmentTime);
        }
    }

    public void createDoctor(String fullName, String email, String phone, String password, long departmentId, String newDepartmentName, String specialization, String qualification, String availability) throws SQLException {
        if (phone == null || !phone.matches("\\+[1-9][0-9]{7,14}")) {
            throw new IllegalArgumentException("Enter the doctor's mobile number in international format, for example +919876543210.");
        }
        if (newDepartmentName != null && (newDepartmentName.isBlank() || newDepartmentName.trim().length() > 100)) {
            throw new IllegalArgumentException("Enter a department name (up to 100 characters).");
        }
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (newDepartmentName != null) {
                    try (PreparedStatement insertDepartment = connection.prepareStatement("INSERT INTO departments(name, description, active) VALUES(?,NULL,TRUE) ON DUPLICATE KEY UPDATE active=TRUE")) {
                        insertDepartment.setString(1, newDepartmentName.trim());
                        insertDepartment.executeUpdate();
                    }
                    try (PreparedStatement findDepartment = connection.prepareStatement("SELECT department_id FROM departments WHERE name=?")) {
                        findDepartment.setString(1, newDepartmentName.trim());
                        try (ResultSet result = findDepartment.executeQuery()) {
                            if (!result.next()) throw new SQLException("Department id was not found.");
                            departmentId = result.getLong(1);
                        }
                    }
                }
                long userId;
                try (PreparedStatement user = connection.prepareStatement("INSERT INTO users(full_name, email, password_hash, role, phone) VALUES(?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
                    bind(user, fullName, email.toLowerCase(), PasswordUtil.hash(password), "DOCTOR", phone);
                    user.executeUpdate();
                    try (ResultSet keys = user.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("User id was not generated.");
                        }
                        userId = keys.getLong(1);
                    }
                }
                try (PreparedStatement doctor = connection.prepareStatement("INSERT INTO doctors(user_id, department_id, specialization, qualification, availability_notes) VALUES(?,?,?,?,?)")) {
                    bind(doctor, userId, departmentId == 0 ? null : departmentId, specialization, qualification, availability);
                    doctor.executeUpdate();
                }
                connection.commit();
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public void updateDoctorPhone(long userId, String phone) throws SQLException {
        if (userId <= 0 || phone == null || !phone.matches("\\+[1-9][0-9]{7,14}")) {
            throw new IllegalArgumentException("Enter a valid international-format mobile number, for example +919876543210.");
        }
        int changed = update("UPDATE users SET phone=? WHERE user_id=? AND role='DOCTOR' AND status='ACTIVE'", phone, userId);
        if (changed == 0) {
            Map<String, Object> row = query("SELECT phone FROM users WHERE user_id=? AND role='DOCTOR' AND status='ACTIVE'", userId).stream().findFirst().orElse(null);
            if (row == null) throw new IllegalArgumentException("Active doctor account not found.");
        }
    }

    public void createNursingStaff(String fullName, String email, String phone, String password, String staffType,
                                   String designation, long departmentId, String shift) throws SQLException {
        createNursingStaff(fullName, email, phone, password, staffType, designation, departmentId, null, shift);
    }

    public void createNursingStaff(String fullName, String email, String phone, String password, String staffType,
                                   String designation, long departmentId, String newDepartmentName, String shift) throws SQLException {
        String normalizedPhone = normalizeNursingRegistrationPhone(phone);
        if (phone != null && !phone.isBlank() && normalizedPhone == null) {
            throw new IllegalArgumentException("Enter a valid phone number with 7 to 15 digits. Country code is optional.");
        }
        if (!"NURSE".equals(staffType) && !"PARAMEDICAL".equals(staffType)) throw new IllegalArgumentException("Choose Nurse or Paramedical staff.");
        if (fullName == null || fullName.isBlank() || fullName.length() > 120 || !InputValidator.isValidEmail(email) || email.length() > 160
                || designation == null || designation.isBlank() || designation.length() > 120
                || !InputValidator.isStrongPassword(password) || shift != null && shift.length() > 40) {
            throw new IllegalArgumentException("Enter valid staff details and a strong password (8+ characters with uppercase, lowercase, and a number).");
        }
        if (newDepartmentName != null && (newDepartmentName.isBlank() || newDepartmentName.trim().length() > 100)) {
            throw new IllegalArgumentException("Enter a department name (up to 100 characters).");
        }
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (newDepartmentName != null) {
                    try (PreparedStatement insertDepartment = connection.prepareStatement("INSERT INTO departments(name, description, active) VALUES(?,NULL,TRUE) ON DUPLICATE KEY UPDATE active=TRUE")) {
                        insertDepartment.setString(1, newDepartmentName.trim());
                        insertDepartment.executeUpdate();
                    }
                    try (PreparedStatement findDepartment = connection.prepareStatement("SELECT department_id FROM departments WHERE name=?")) {
                        findDepartment.setString(1, newDepartmentName.trim());
                        try (ResultSet result = findDepartment.executeQuery()) {
                            if (!result.next()) throw new SQLException("Department id was not found.");
                            departmentId = result.getLong(1);
                        }
                    }
                }
                long userId;
                try (PreparedStatement user = connection.prepareStatement("INSERT INTO users(full_name,email,password_hash,role,phone,status) VALUES(?,?,?,?,?,'PENDING_APPROVAL')", Statement.RETURN_GENERATED_KEYS)) {
                    bind(user, fullName.trim(), email.trim().toLowerCase(), PasswordUtil.hash(password), staffType, normalizedPhone);
                    user.executeUpdate();
                    try (ResultSet keys = user.getGeneratedKeys()) { if (!keys.next()) throw new SQLException("User id was not generated."); userId = keys.getLong(1); }
                }
                try (PreparedStatement staff = connection.prepareStatement("INSERT INTO nursing_staff(user_id,staff_type,designation,department_id,shift_name) VALUES(?,?,?,?,?)")) {
                    bind(staff, userId, staffType, designation.trim(), departmentId == 0 ? null : departmentId, emptyToNull(shift));
                    staff.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public List<Map<String, Object>> nursingStaff() throws SQLException {
        return query("SELECT u.user_id,u.full_name,u.email,u.phone,u.status,ns.staff_type,ns.designation,ns.department_id,ns.shift_name,ns.availability_notes,dep.name AS department "
                + "FROM nursing_staff ns JOIN users u ON u.user_id=ns.user_id LEFT JOIN departments dep ON dep.department_id=ns.department_id ORDER BY u.full_name");
    }

    public List<Map<String,Object>> activeNursingStaff() throws SQLException {
        return query("SELECT u.user_id,u.full_name,u.status,ns.staff_type,ns.designation,ns.department_id,ns.shift_name,ns.availability_notes,dep.name AS department FROM nursing_staff ns JOIN users u ON u.user_id=ns.user_id LEFT JOIN departments dep ON dep.department_id=ns.department_id WHERE u.status='ACTIVE' ORDER BY u.full_name");
    }

    public List<Map<String,Object>> attendanceStaff() throws SQLException {
        return query("SELECT u.user_id,u.full_name,u.status,u.role,COALESCE(ns.staff_type,u.role) AS staff_type,"
                + "COALESCE(ns.designation,d.specialization) AS designation,COALESCE(ns.department_id,d.department_id) AS department_id,"
                + "ns.shift_name,ns.availability_notes,COALESCE(nd.name,dd.name) AS department FROM users u "
                + "LEFT JOIN nursing_staff ns ON ns.user_id=u.user_id LEFT JOIN doctors d ON d.user_id=u.user_id "
                + "LEFT JOIN departments nd ON nd.department_id=ns.department_id LEFT JOIN departments dd ON dd.department_id=d.department_id "
                + "WHERE u.role IN ('DOCTOR','NURSE','PARAMEDICAL') ORDER BY u.full_name");
    }

    public List<Map<String,Object>> nursingAssignments() throws SQLException {
        return query("SELECT na.admission_id,na.user_id,na.assigned_at,staff.full_name AS staff_name,ns.staff_type,pu.full_name AS patient_name,ad.admitted_at,b.bed_number,b.ward "
                + "FROM nursing_assignments na JOIN admissions ad ON ad.admission_id=na.admission_id JOIN patients p ON p.patient_id=ad.patient_id "
                + "JOIN users pu ON pu.user_id=p.user_id JOIN beds b ON b.bed_id=ad.bed_id JOIN users staff ON staff.user_id=na.user_id "
                + "JOIN nursing_staff ns ON ns.user_id=staff.user_id WHERE ad.status='ACTIVE' ORDER BY pu.full_name");
    }

    public void assignNursingAdmission(long admissionId, long staffUserId, long adminUserId) throws SQLException {
        if (admissionId <= 0 || staffUserId <= 0 || adminUserId <= 0) throw new IllegalArgumentException("Choose an active admission and approved nursing staff member.");
        // Use a validated INSERT...SELECT so stale or forged form IDs cannot create invalid assignments.
        String sql = "INSERT INTO nursing_assignments(admission_id,user_id,assigned_by) "
                + "SELECT ad.admission_id,?,? FROM admissions ad JOIN users staff ON staff.user_id=? "
                + "JOIN nursing_staff ns ON ns.user_id=staff.user_id WHERE ad.admission_id=? AND ad.status='ACTIVE' "
                + "AND staff.role IN ('NURSE','PARAMEDICAL') AND staff.status='ACTIVE' "
                + "ON DUPLICATE KEY UPDATE user_id=VALUES(user_id),assigned_by=VALUES(assigned_by),assigned_at=CURRENT_TIMESTAMP";
        try (Connection c=DatabaseUtil.getConnection(); PreparedStatement p=c.prepareStatement(sql)) {
            p.setLong(1,staffUserId);p.setLong(2,adminUserId);p.setLong(3,staffUserId);p.setLong(4,admissionId);
            if (p.executeUpdate() == 0) throw new IllegalArgumentException("Choose an active admission and approved nursing staff member.");
        }
    }

    public void removeNursingAssignment(long admissionId) throws SQLException {
        if (admissionId <= 0) throw new IllegalArgumentException("Choose a valid admission.");
        update("DELETE FROM nursing_assignments WHERE admission_id=?", admissionId);
    }

    public void approveNursingStaff(long userId) throws SQLException {
        if (userId <= 0 || update("UPDATE users u JOIN nursing_staff ns ON ns.user_id=u.user_id SET u.status='ACTIVE' WHERE u.user_id=? AND u.role IN ('NURSE','PARAMEDICAL') AND u.status='PENDING_APPROVAL'", userId) != 1)
            throw new IllegalArgumentException("Pending nursing staff account not found.");
    }

    public void deactivateNursingStaff(long userId) throws SQLException {
        if (userId <= 0 || update("UPDATE users u JOIN nursing_staff ns ON ns.user_id=u.user_id SET u.status='INACTIVE' WHERE u.user_id=? AND u.role IN ('NURSE','PARAMEDICAL') AND u.status='ACTIVE'", userId) != 1)
            throw new IllegalArgumentException("Active nursing staff account not found.");
    }

    public void deleteInactiveNursingStaff(long userId) throws SQLException {
        if (userId <= 0) throw new IllegalArgumentException("Select a valid nursing staff account.");
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement staff = connection.prepareStatement(
                        "SELECT u.user_id FROM users u JOIN nursing_staff ns ON ns.user_id=u.user_id WHERE u.user_id=? AND u.role IN ('NURSE','PARAMEDICAL') AND u.status='INACTIVE' FOR UPDATE")) {
                    staff.setLong(1, userId);
                    try (ResultSet rs = staff.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Only inactive nursing or paramedical accounts can be deleted.");
                    }
                }
                if (hasReferencingRows(connection, "users", "user_id", userId, "nursing_staff")) {
                    throw new IllegalArgumentException("This staff account has linked attendance, admission assignments, or other hospital history. Keep it inactive so those records stay connected.");
                }
                try (PreparedStatement deleteStaff = connection.prepareStatement("DELETE FROM nursing_staff WHERE user_id=?")) {
                    deleteStaff.setLong(1, userId);
                    if (deleteStaff.executeUpdate() != 1) throw new IllegalArgumentException("Inactive nursing staff account not found.");
                }
                try (PreparedStatement deleteUser = connection.prepareStatement("DELETE FROM users WHERE user_id=? AND role IN ('NURSE','PARAMEDICAL') AND status='INACTIVE'")) {
                    deleteUser.setLong(1, userId);
                    if (deleteUser.executeUpdate() != 1) throw new IllegalArgumentException("Only inactive nursing or paramedical accounts can be deleted.");
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                if (ex instanceof SQLException sql && sql.getErrorCode() == 1451) {
                    throw new IllegalArgumentException("This staff account has linked hospital records. Keep it inactive so the history stays connected.");
                }
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public void updateNursingStaffAdmin(long userId, String staffType, String designation, long departmentId, String shift, String availability) throws SQLException {
        if (userId <= 0 || (!"NURSE".equals(staffType) && !"PARAMEDICAL".equals(staffType)) || designation == null || designation.isBlank() || designation.length() > 120
                || shift != null && shift.length() > 40 || (!"Present".equals(availability) && !"On Leave".equals(availability)))
            throw new IllegalArgumentException("Enter valid nursing staff details.");
        try (Connection c=DatabaseUtil.getConnection()) { c.setAutoCommit(false); try {
            int changed=update(c,"UPDATE users u JOIN nursing_staff ns ON ns.user_id=u.user_id SET u.role=?,ns.staff_type=?,ns.designation=?,ns.department_id=?,ns.shift_name=?,ns.availability_notes=? WHERE u.user_id=? AND u.status IN ('ACTIVE','PENDING_APPROVAL','INACTIVE')",staffType,staffType,designation.trim(),departmentId<=0?null:departmentId,emptyToNull(shift),availability,userId);
            if(changed!=1)throw new IllegalArgumentException("Nursing staff account not found."); c.commit();
        } catch(SQLException|RuntimeException ex){c.rollback();throw ex;} }
    }

    public void setNursingAssignment(long userId, long departmentId, String shift) throws SQLException {
        if (shift != null && shift.length() > 40) throw new IllegalArgumentException("Shift must be 40 characters or fewer.");
        update("UPDATE nursing_staff SET department_id=?,shift_name=? WHERE user_id=?", departmentId <= 0 ? null : departmentId, emptyToNull(shift), userId);
        if (query("SELECT user_id FROM nursing_staff WHERE user_id=?", userId).isEmpty()) throw new IllegalArgumentException("Nursing staff record not found.");
    }

    public void setNursingAvailability(long userId, String availability) throws SQLException {
        if (availability == null || !java.util.Set.of("Present","Unavailable","On Leave").contains(availability)) throw new IllegalArgumentException("Choose Available, Unavailable, or On Leave.");
        update("UPDATE nursing_staff SET availability_notes=? WHERE user_id=?", availability, userId);
        if (query("SELECT user_id FROM nursing_staff WHERE user_id=?", userId).isEmpty()) throw new IllegalArgumentException("Nursing staff record not found.");
    }

    public void setNursingAttendanceStatus(long userId, java.time.LocalDate date, String status) throws SQLException {
        if(userId<=0||date==null||date.isAfter(java.time.LocalDate.now())||status==null||!java.util.Set.of("ABSENT","HALF_DAY","LEAVE").contains(status))throw new IllegalArgumentException("Choose a valid staff member, past or current date, and attendance status.");
        try(Connection c=DatabaseUtil.getConnection();PreparedStatement p=c.prepareStatement("INSERT INTO nursing_attendance(user_id,attendance_date,status) SELECT user_id,?,? FROM users WHERE user_id=? AND role IN ('DOCTOR','NURSE','PARAMEDICAL') ON DUPLICATE KEY UPDATE check_in=IF(VALUES(status) IN ('ABSENT','LEAVE'),NULL,check_in),check_out=IF(VALUES(status) IN ('ABSENT','LEAVE'),NULL,check_out),status=VALUES(status)")){
            p.setDate(1,java.sql.Date.valueOf(date));p.setString(2,status);p.setLong(3,userId);if(p.executeUpdate()==0)throw new IllegalArgumentException("Nursing staff account not found.");
        }
    }

    public void editNursingAttendance(long userId, java.time.LocalDate date, String status, String checkIn, String checkOut) throws SQLException {
        if (userId <= 0 || date == null || date.isAfter(java.time.LocalDate.now())
                || status == null || !java.util.Set.of("PRESENT", "ABSENT", "HALF_DAY", "LEAVE").contains(status)) {
            throw new IllegalArgumentException("Choose a valid staff member, past or current date, and attendance status.");
        }
        java.sql.Time inTime = parseAttendanceTime(checkIn);
        java.sql.Time outTime = parseAttendanceTime(checkOut);
        if ("ABSENT".equals(status) || "LEAVE".equals(status)) { inTime = null; outTime = null; }
        int changed = update("UPDATE nursing_attendance SET check_in=?,check_out=?,status=? WHERE user_id=? AND attendance_date=?",
                inTime, outTime, status, userId, java.sql.Date.valueOf(date));
        if (changed == 0 && query("SELECT attendance_id FROM nursing_attendance WHERE user_id=? AND attendance_date=?", userId, java.sql.Date.valueOf(date)).isEmpty()) {
            throw new IllegalArgumentException("Attendance record was not found for that staff member and date.");
        }
    }

    public void deleteNursingAttendance(long userId, java.time.LocalDate date) throws SQLException {
        if (userId <= 0 || date == null) throw new IllegalArgumentException("Choose a valid staff member and attendance date.");
        int deleted = update("DELETE FROM nursing_attendance WHERE user_id=? AND attendance_date=?", userId, java.sql.Date.valueOf(date));
        if (deleted != 1) throw new IllegalArgumentException("Attendance record was not found for that staff member and date.");
    }

    private java.sql.Time parseAttendanceTime(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            String normalized = value.trim();
            if (normalized.matches("\\d{2}:\\d{2}")) normalized += ":00";
            return java.sql.Time.valueOf(java.time.LocalTime.parse(normalized));
        } catch (java.time.DateTimeException ex) {
            throw new IllegalArgumentException("Enter valid check-in and check-out times.");
        }
    }

    public Map<String,Object> nursingStaffProfile(long userId) throws SQLException {
        return query("SELECT ns.availability_notes FROM nursing_staff ns JOIN users u ON u.user_id=ns.user_id WHERE ns.user_id=? AND u.status='ACTIVE'",userId).stream().findFirst().orElse(Map.of("availability_notes","Present"));
    }

    public List<Map<String,Object>> attendanceForStaff(long userId) throws SQLException {
        return query("SELECT attendance_date,check_in,check_out,check_in_latitude,check_in_longitude,check_in_accuracy_m,check_out_latitude,check_out_longitude,check_out_accuracy_m,status,"
                + "CASE WHEN check_in IS NOT NULL AND check_out IS NOT NULL THEN TIME_FORMAT(TIMEDIFF(check_out,check_in),'%H:%i') ELSE NULL END AS hours_worked,"
                + "(attendance_date=CURRENT_DATE) AS is_today FROM nursing_attendance WHERE user_id=? ORDER BY attendance_date DESC LIMIT 90",userId);
    }

    public Map<String,Object> doctorAttendanceEmailDetails(long userId) throws SQLException {
        return query("SELECT u.full_name,u.email,na.attendance_date,na.check_in,na.check_out,"
                + "na.check_in_latitude,na.check_in_longitude,na.check_in_accuracy_m,"
                + "na.check_out_latitude,na.check_out_longitude,na.check_out_accuracy_m "
                + "FROM nursing_attendance na JOIN users u ON u.user_id=na.user_id "
                + "WHERE na.user_id=? AND na.attendance_date=CURRENT_DATE AND u.role='DOCTOR' AND u.status='ACTIVE'", userId)
                .stream().findFirst().orElse(null);
    }

    public void recordNursingAttendance(long userId, String action, String latitude, String longitude, String accuracy) throws SQLException {
        if (!"checkIn".equals(action) && !"checkOut".equals(action)) throw new IllegalArgumentException("Choose check-in or check-out.");
        double lat = parseCoordinate(latitude, -90, 90, "Location could not be read. Allow location access and try again.");
        double lon = parseCoordinate(longitude, -180, 180, "Location could not be read. Allow location access and try again.");
        double accuracyMeters = parseCoordinate(accuracy, 0, 100000, "Location accuracy is missing. Allow location access and try again.");
        ensureInsideAttendanceGeofence(lat, lon, accuracyMeters);
        if ("checkIn".equals(action)) {
            try (Connection c=DatabaseUtil.getConnection(); PreparedStatement p=c.prepareStatement("INSERT INTO nursing_attendance(user_id,attendance_date,check_in,check_in_latitude,check_in_longitude,check_in_accuracy_m,status) SELECT ?,CURRENT_DATE,CURRENT_TIME,?,?,?,'PRESENT' FROM users WHERE user_id=? AND role IN ('DOCTOR','NURSE','PARAMEDICAL') AND status='ACTIVE'")) {
                p.setLong(1,userId);p.setDouble(2,lat);p.setDouble(3,lon);p.setDouble(4,accuracyMeters);p.setLong(5,userId); if(p.executeUpdate()!=1)throw new IllegalArgumentException("Active nursing staff account not found.");
            } catch(SQLException ex) { if(ex.getErrorCode()==1062)throw new IllegalArgumentException("Attendance has already been started for today."); throw ex; }
        } else {
            int changed=update("UPDATE nursing_attendance a JOIN users u ON u.user_id=a.user_id SET a.check_out=CURRENT_TIME,a.check_out_latitude=?,a.check_out_longitude=?,a.check_out_accuracy_m=? WHERE a.user_id=? AND a.attendance_date=CURRENT_DATE AND a.check_out IS NULL AND a.status='PRESENT' AND u.status='ACTIVE'",lat,lon,accuracyMeters,userId);
            if(changed!=1)throw new IllegalArgumentException("Check in first; today's attendance may already be complete.");
        }
    }

    private double parseCoordinate(String value, double min, double max, String error) {
        try {
            double parsed = Double.parseDouble(value);
            if (Double.isFinite(parsed) && parsed >= min && parsed <= max) return parsed;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException(error);
    }

    private void ensureInsideAttendanceGeofence(double latitude, double longitude, double accuracyMeters) throws SQLException {
        Map<String, Object> geofence = attendanceGeofence();
        if (!Boolean.TRUE.equals(geofence.get("configured"))) {
            throw new IllegalArgumentException("Hospital attendance area is not set yet. Ask the administrator to set the location from the hospital.");
        }
        double centerLat = ((Number) geofence.get("latitude")).doubleValue();
        double centerLon = ((Number) geofence.get("longitude")).doubleValue();
        double radius = ((Number) geofence.get("radiusMeters")).doubleValue();
        if (accuracyMeters > Math.min(100, radius)) {
            throw new IllegalArgumentException("Your location is not accurate enough. Turn on precise location and try again.");
        }
        double earthRadiusMeters = 6_371_000;
        double lat1 = Math.toRadians(centerLat);
        double lat2 = Math.toRadians(latitude);
        double deltaLat = Math.toRadians(latitude - centerLat);
        double deltaLon = Math.toRadians(longitude - centerLon);
        double haversine = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2);
        double distanceMeters = 2 * earthRadiusMeters * Math.atan2(Math.sqrt(haversine), Math.sqrt(1 - haversine));
        if (distanceMeters > radius) {
            throw new IllegalArgumentException("You are outside the hospital attendance area (" + Math.round(distanceMeters) + " m away). Check-in and check-out are allowed only within " + Math.round(radius) + " m of the hospital.");
        }
    }

    public Map<String, Object> attendanceGeofence() throws SQLException {
        Map<String, String> settings = new java.util.HashMap<>();
        try (Connection connection = DatabaseUtil.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT setting_key,setting_value FROM app_settings WHERE setting_key IN ('attendance.latitude','attendance.longitude','attendance.radius_meters')");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) settings.put(rs.getString(1), rs.getString(2));
        }
        String latitude = settings.get("attendance.latitude");
        String longitude = settings.get("attendance.longitude");
        String radius = settings.get("attendance.radius_meters");
        if (latitude == null || longitude == null || radius == null) return Map.of("configured", false, "radiusMeters", 100);
        try {
            double lat = Double.parseDouble(latitude), lon = Double.parseDouble(longitude), radiusValue = Double.parseDouble(radius);
            if (!Double.isFinite(lat) || lat < -90 || lat > 90 || !Double.isFinite(lon) || lon < -180 || lon > 180 || !Double.isFinite(radiusValue) || radiusValue < 25 || radiusValue > 5000) {
                return Map.of("configured", false, "radiusMeters", 100);
            }
            return Map.of("configured", true, "latitude", lat, "longitude", lon, "radiusMeters", radiusValue);
        } catch (NumberFormatException ex) {
            return Map.of("configured", false, "radiusMeters", 100);
        }
    }

    public void saveAttendanceGeofence(String latitude, String longitude, String radiusMeters) throws SQLException {
        double lat = parseCoordinate(latitude, -90, 90, "Allow the browser to read the hospital's current location.");
        double lon = parseCoordinate(longitude, -180, 180, "Allow the browser to read the hospital's current location.");
        double radius = parseCoordinate(radiusMeters, 25, 5000, "Enter an allowed radius between 25 and 5000 meters.");
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement("INSERT INTO app_settings(setting_key,setting_value) VALUES(?,?) ON DUPLICATE KEY UPDATE setting_value=VALUES(setting_value)")) {
                String[][] values = {{"attendance.latitude", Double.toString(lat)}, {"attendance.longitude", Double.toString(lon)}, {"attendance.radius_meters", Double.toString(radius)}};
                for (String[] value : values) {
                    statement.setString(1, value[0]);
                    statement.setString(2, value[1]);
                    statement.addBatch();
                }
                statement.executeBatch();
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public List<Map<String,Object>> nursingAttendanceReport(java.time.LocalDate from, java.time.LocalDate to, Long userId, String role, String status) throws SQLException {
        StringBuilder sql=new StringBuilder("SELECT a.attendance_id,a.attendance_date,a.check_in,a.check_out,a.check_in_latitude,a.check_in_longitude,a.check_in_accuracy_m,a.check_out_latitude,a.check_out_longitude,a.check_out_accuracy_m,a.status,CASE WHEN a.check_in IS NOT NULL AND a.check_out IS NOT NULL THEN TIME_FORMAT(TIMEDIFF(a.check_out,a.check_in),'%H:%i') ELSE NULL END AS hours_worked,u.user_id,u.full_name,u.email,u.role,COALESCE(ns.staff_type,u.role) AS staff_type,COALESCE(ns.designation,d.specialization) AS designation,ns.shift_name,ns.availability_notes,COALESCE(nd.name,dd.name) AS department FROM nursing_attendance a JOIN users u ON u.user_id=a.user_id LEFT JOIN nursing_staff ns ON ns.user_id=u.user_id LEFT JOIN doctors d ON d.user_id=u.user_id LEFT JOIN departments nd ON nd.department_id=ns.department_id LEFT JOIN departments dd ON dd.department_id=d.department_id WHERE a.attendance_date BETWEEN ? AND ?");
        List<Object> params=new ArrayList<>(List.of(from,to));
        if(userId!=null){sql.append(" AND u.user_id=?");params.add(userId);} if(role!=null){sql.append(" AND u.role=?");params.add(role);} if(status!=null){sql.append(" AND a.status=?");params.add(status);}
        sql.append(" ORDER BY a.attendance_date DESC,u.full_name");return query(sql.toString(),params.toArray());
    }

    public List<Map<String, Object>> activeAdmissionsForNursing() throws SQLException {
        return query("SELECT ad.admission_id,ad.admitted_at,p.patient_id,pu.full_name AS patient_name,pu.phone AS patient_phone,p.blood_group,p.emergency_contact,"
                + "b.bed_number,b.ward,dep.name AS department FROM admissions ad JOIN patients p ON p.patient_id=ad.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "JOIN beds b ON b.bed_id=ad.bed_id LEFT JOIN departments dep ON dep.department_id=b.department_id WHERE ad.status='ACTIVE' ORDER BY b.ward,b.bed_number");
    }

    public List<Map<String, Object>> assignedAdmissionsForStaff(long staffUserId) throws SQLException {
        return query("SELECT ad.admission_id,ad.admitted_at,p.patient_id,pu.full_name AS patient_name,pu.phone AS patient_phone,p.blood_group,p.emergency_contact,"
                + "b.bed_number,b.ward,dep.name AS department FROM nursing_assignments na JOIN admissions ad ON ad.admission_id=na.admission_id "
                + "JOIN patients p ON p.patient_id=ad.patient_id JOIN users pu ON pu.user_id=p.user_id JOIN beds b ON b.bed_id=ad.bed_id "
                + "LEFT JOIN departments dep ON dep.department_id=b.department_id JOIN nursing_staff ns ON ns.user_id=na.user_id "
                + "JOIN users staff ON staff.user_id=na.user_id WHERE na.user_id=? AND ad.status='ACTIVE' AND staff.status='ACTIVE' "
                + "AND staff.role IN ('NURSE','PARAMEDICAL') ORDER BY b.ward,b.bed_number", staffUserId);
    }

    public List<Map<String, Object>> nursingNotesForAdmission(long admissionId) throws SQLException {
        return query("SELECT nn.*,u.full_name AS nurse_name FROM nursing_notes nn JOIN users u ON u.user_id=nn.nurse_user_id WHERE nn.admission_id=? ORDER BY nn.created_at DESC", admissionId);
    }

    public List<Map<String, Object>> allNursingNotes() throws SQLException {
        return query("SELECT nn.*,u.full_name AS nurse_name,pu.full_name AS patient_name,b.bed_number,b.ward FROM nursing_notes nn "
                + "JOIN users u ON u.user_id=nn.nurse_user_id JOIN admissions ad ON ad.admission_id=nn.admission_id JOIN patients p ON p.patient_id=ad.patient_id "
                + "JOIN users pu ON pu.user_id=p.user_id JOIN beds b ON b.bed_id=ad.bed_id ORDER BY nn.created_at DESC");
    }

    public List<Map<String, Object>> nursingNotesForStaff(long staffUserId) throws SQLException {
        return query("SELECT nn.*,u.full_name AS nurse_name,pu.full_name AS patient_name,b.bed_number,b.ward FROM nursing_notes nn "
                + "JOIN users u ON u.user_id=nn.nurse_user_id JOIN admissions ad ON ad.admission_id=nn.admission_id JOIN patients p ON p.patient_id=ad.patient_id "
                + "JOIN users pu ON pu.user_id=p.user_id JOIN beds b ON b.bed_id=ad.bed_id WHERE nn.nurse_user_id=? ORDER BY nn.created_at DESC LIMIT 200",staffUserId);
    }

    public void addNursingDetails(long nurseUserId, long admissionId, String temperature, String pulse, String bloodPressure,
                                  String oxygen, String careDetails) throws SQLException {
        if (careDetails == null || careDetails.isBlank() || careDetails.length() > 4000) throw new IllegalArgumentException("Enter care details (up to 4,000 characters).");
        java.math.BigDecimal temp = decimalInRange(temperature, "temperature", new java.math.BigDecimal("25"), new java.math.BigDecimal("45"));
        java.math.BigDecimal spo2 = decimalInRange(oxygen, "oxygen saturation", new java.math.BigDecimal("0"), new java.math.BigDecimal("100"));
        Integer pulseValue = integerInRange(pulse, "pulse", 0, 400);
        if (bloodPressure != null && !bloodPressure.isBlank() && (bloodPressure.length() > 20 || !bloodPressure.matches("\\d{1,3}/\\d{1,3}"))) throw new IllegalArgumentException("Enter blood pressure as systolic/diastolic, for example 120/80.");
        int allowed = query("SELECT 1 AS allowed FROM admissions ad JOIN nursing_staff ns ON ns.user_id=? JOIN users u ON u.user_id=ns.user_id "
                + "JOIN nursing_assignments na ON na.admission_id=ad.admission_id AND na.user_id=ns.user_id "
                + "WHERE ad.admission_id=? AND ad.status='ACTIVE' AND u.status='ACTIVE' AND ns.availability_notes='Present'", nurseUserId, admissionId).size();
        if (allowed == 0) throw new IllegalArgumentException("This active admission cannot be updated by your account.");
        try (Connection connection = DatabaseUtil.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO nursing_notes(admission_id,nurse_user_id,temperature_c,pulse_bpm,blood_pressure,oxygen_saturation,care_details) VALUES(?,?,?,?,?,?,?)")) {
            bind(statement, admissionId, nurseUserId, temp, pulseValue, emptyToNull(bloodPressure), spo2, careDetails.trim());
            statement.executeUpdate();
        }
    }

    public void editNursingDetails(long nurseUserId, long noteId, String temperature, String pulse, String bloodPressure,
                                   String oxygen, String careDetails) throws SQLException {
        if (nurseUserId <= 0 || noteId <= 0 || careDetails == null || careDetails.isBlank() || careDetails.length() > 4000)
            throw new IllegalArgumentException("Enter valid care details (up to 4,000 characters).");
        java.math.BigDecimal temp = decimalInRange(temperature, "temperature", new java.math.BigDecimal("25"), new java.math.BigDecimal("45"));
        java.math.BigDecimal spo2 = decimalInRange(oxygen, "oxygen saturation", new java.math.BigDecimal("0"), new java.math.BigDecimal("100"));
        Integer pulseValue = integerInRange(pulse, "pulse", 0, 400);
        if (bloodPressure != null && !bloodPressure.isBlank() && (bloodPressure.length() > 20 || !bloodPressure.matches("\\d{1,3}/\\d{1,3}")))
            throw new IllegalArgumentException("Enter blood pressure as systolic/diastolic, for example 120/80.");
        int changed = update("UPDATE nursing_notes SET temperature_c=?,pulse_bpm=?,blood_pressure=?,oxygen_saturation=?,care_details=? WHERE nursing_note_id=? AND nurse_user_id=?",
                temp, pulseValue, emptyToNull(bloodPressure), spo2, careDetails.trim(), noteId, nurseUserId);
        if (changed == 0 && query("SELECT nursing_note_id FROM nursing_notes WHERE nursing_note_id=? AND nurse_user_id=?", noteId, nurseUserId).isEmpty())
            throw new IllegalArgumentException("You can edit only nursing details recorded by your account.");
    }

    private java.math.BigDecimal decimalInRange(String value, String label, java.math.BigDecimal minimum, java.math.BigDecimal maximum) {
        if (value == null || value.isBlank()) return null;
        try {
            java.math.BigDecimal parsed = new java.math.BigDecimal(value);
            if (parsed.compareTo(minimum) < 0 || parsed.compareTo(maximum) > 0) throw new NumberFormatException();
            return parsed;
        } catch (NumberFormatException ex) { throw new IllegalArgumentException("Enter a valid " + label + " value."); }
    }

    private Integer integerInRange(String value, String label, int minimum, int maximum) {
        if (value == null || value.isBlank()) return null;
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < minimum || parsed > maximum) throw new NumberFormatException();
            return parsed;
        } catch (NumberFormatException ex) { throw new IllegalArgumentException("Enter a valid " + label + " value."); }
    }

    public void setDepartmentActive(long departmentId, boolean active) throws SQLException {
        update("UPDATE departments SET active=? WHERE department_id=?", active, departmentId);
    }

    public record AppointmentBooking(long appointmentId, boolean waitlisted) { }

    public List<LocalTime> availableAppointmentSlots(long doctorId, java.time.LocalDate date) throws SQLException {
        if (doctorId <= 0 || date == null || date.isBefore(java.time.LocalDate.now()) || date.isAfter(java.time.LocalDate.now().plusDays(90))) return List.of();
        List<Map<String,Object>> doctors = query("SELECT d.work_start,d.work_end,d.availability_notes,u.status,COALESCE(dep.active,TRUE) active FROM doctors d JOIN users u ON u.user_id=d.user_id LEFT JOIN departments dep ON dep.department_id=d.department_id WHERE d.doctor_id=?", doctorId);
        if (doctors.isEmpty() || !"ACTIVE".equals(doctors.get(0).get("status")) || Boolean.FALSE.equals(doctors.get(0).get("active")) || "On Leave".equalsIgnoreCase(String.valueOf(doctors.get(0).get("availability_notes")))) return List.of();
        Object fromValue=doctors.get(0).get("work_start"), untilValue=doctors.get(0).get("work_end");
        LocalTime from=fromValue instanceof java.sql.Time t?t.toLocalTime():(LocalTime)fromValue;
        LocalTime until=untilValue instanceof java.sql.Time t?t.toLocalTime():(LocalTime)untilValue;
        return AppointmentSlotPolicy.available(date,from,until,LocalDateTime.now(),candidate-> {
            try { return !overlappingAppointmentTimes(doctorId,candidate).isEmpty(); }
            catch(SQLException ex){throw new java.util.concurrent.CompletionException(ex);}
        });
    }

    private List<LocalDateTime> overlappingAppointmentTimes(long doctorId, LocalDateTime start) throws SQLException {
        return query("SELECT appointment_time FROM appointments WHERE doctor_id=? AND status IN ('PENDING','CONFIRMED') AND appointment_time < ? AND DATE_ADD(appointment_time,INTERVAL 15 MINUTE) > ?", doctorId, start.plusMinutes(15), start)
                .stream().map(row -> (LocalDateTime) row.get("appointment_time")).toList();
    }

    public AppointmentBooking bookAppointment(long patientId, long doctorId, LocalDateTime requestedTime, String reason, String requestKey) throws SQLException {
        validateAppointmentSlot(requestedTime, reason);
        if (requestKey == null || !requestKey.matches("[0-9a-fA-F-]{36}")) throw new IllegalArgumentException("Refresh the page and submit the appointment again.");
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement prior = connection.prepareStatement("SELECT appointment_id,status FROM appointments WHERE request_key=? AND patient_id=? FOR UPDATE")) {
                    bind(prior, requestKey, patientId);
                    try (ResultSet rs = prior.executeQuery()) {
                        if (rs.next()) { long id=rs.getLong("appointment_id"); boolean waitlisted="WAITLISTED".equals(rs.getString("status")); connection.commit(); return new AppointmentBooking(id, waitlisted); }
                    }
                }
                try (PreparedStatement patient = connection.prepareStatement("SELECT p.patient_id FROM patients p JOIN users u ON u.user_id=p.user_id WHERE p.patient_id=? AND u.role='PATIENT' AND u.status='ACTIVE' FOR UPDATE")) {
                    bind(patient, patientId);
                    try (ResultSet rs = patient.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Patient profile is not available.");
                    }
                }
                try (PreparedStatement doctor = connection.prepareStatement("SELECT d.doctor_id, d.availability_notes,d.work_start,d.work_end FROM doctors d JOIN users u ON u.user_id=d.user_id LEFT JOIN departments dep ON dep.department_id=d.department_id WHERE d.doctor_id=? AND u.status='ACTIVE' AND (d.department_id IS NULL OR dep.active=TRUE) FOR UPDATE")) {
                    bind(doctor, doctorId);
                    try (ResultSet rs = doctor.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Selected doctor is not currently available.");
                        if ("On Leave".equalsIgnoreCase(rs.getString("availability_notes"))) throw new IllegalArgumentException("This doctor is currently on leave. Please choose another doctor or date.");
                        LocalTime start=rs.getTime("work_start").toLocalTime(), end=rs.getTime("work_end").toLocalTime();
                        if(requestedTime.toLocalTime().isBefore(start)||requestedTime.toLocalTime().plusMinutes(15).isAfter(end)) throw new IllegalArgumentException("Choose a time within the doctor's working hours.");
                    }
                }
                if (!overlappingAppointmentTimes(connection, doctorId, requestedTime, null).isEmpty()) throw new IllegalArgumentException("That appointment slot has just been booked. Choose another available time.");
                boolean waitlisted = false;
                String initialStatus = "PENDING";
                long appointmentId;
                try (PreparedStatement insert = connection.prepareStatement("INSERT INTO appointments(patient_id, doctor_id, appointment_time, reason, status, request_key) VALUES(?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
                    bind(insert, patientId, doctorId, requestedTime, reason.trim(), initialStatus, requestKey);
                    insert.executeUpdate();
                    try (ResultSet keys = insert.getGeneratedKeys()) { if (!keys.next()) throw new SQLException("Appointment reference was not created."); appointmentId = keys.getLong(1); }
                }
                connection.commit();
                return new AppointmentBooking(appointmentId, waitlisted);
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally { connection.setAutoCommit(true); }
        }
    }

    private void validateAppointmentSlot(LocalDateTime when, String reason) {
        if (when == null || when.getMinute() % 15 != 0 || when.getSecond() != 0 || when.getNano() != 0) {
            throw new IllegalArgumentException("Choose a start time in fixed 15-minute intervals.");
        }
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        if (when.isBefore(now.plusMinutes(15)) || when.isAfter(now.plusDays(90))) {
            throw new IllegalArgumentException("Choose an appointment at least 15 minutes from now and within the next 90 days.");
        }
        if (reason == null || reason.isBlank() || reason.length() > 255) {
            throw new IllegalArgumentException("Enter a reason of up to 255 characters.");
        }
    }

    private LocalDateTime nextAvailableAppointmentTime(Connection connection, long doctorId, LocalDateTime requestedTime,
                                                        Long excludeAppointmentId) throws SQLException {
        LocalDateTime candidate = requestedTime;
        LocalDateTime latestAllowed = LocalDateTime.now().withSecond(0).withNano(0).plusDays(90);
        while (!candidate.isAfter(latestAllowed)) {
            List<LocalDateTime> overlaps = overlappingAppointmentTimes(connection, doctorId, candidate, excludeAppointmentId);
            if (overlaps.isEmpty()) return candidate;
            LocalDateTime next = candidate;
            for (LocalDateTime existingStart : overlaps) {
                LocalDateTime existingEnd = existingStart.plusMinutes(APPOINTMENT_DURATION_MINUTES);
                if (existingEnd.isAfter(next)) next = existingEnd;
            }
            candidate = next;
        }
        throw new IllegalArgumentException("No 15-minute appointment slot is available within the next 90 days.");
    }

    private List<LocalDateTime> overlappingAppointmentTimes(Connection connection, long doctorId, LocalDateTime start,
                                                             Long excludeAppointmentId) throws SQLException {
        String sql = "SELECT appointment_time FROM appointments WHERE doctor_id=? "
                + "AND appointment_time>? AND appointment_time<? "
                + "AND status IN ('PENDING','CONFIRMED')";
        if (excludeAppointmentId != null) sql += " AND appointment_id<>?";
        sql += " ORDER BY appointment_time FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            LocalDateTime earliestPotentialOverlap = start.minusMinutes(APPOINTMENT_DURATION_MINUTES);
            LocalDateTime latestPotentialOverlap = start.plusMinutes(APPOINTMENT_DURATION_MINUTES);
            if (excludeAppointmentId == null) bind(statement, doctorId, earliestPotentialOverlap, latestPotentialOverlap);
            else bind(statement, doctorId, earliestPotentialOverlap, latestPotentialOverlap, excludeAppointmentId);
            List<LocalDateTime> starts = new ArrayList<>();
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) starts.add(rs.getObject("appointment_time", LocalDateTime.class));
            }
            return starts;
        }
    }

    private void promoteNextWaitlistedAppointment(long doctorId, LocalDateTime releasedAt) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement doctor = connection.prepareStatement("SELECT doctor_id FROM doctors WHERE doctor_id=? FOR UPDATE")) {
                    bind(doctor, doctorId);
                    try (ResultSet rs = doctor.executeQuery()) { if (!rs.next()) { connection.commit(); return; } }
                }
                LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
                LocalDateTime availableFrom = releasedAt.isBefore(now) ? now : releasedAt;
                LocalDateTime availableTime = nextAvailableAppointmentTime(connection, doctorId, availableFrom, null);
                long waitlistedId = 0;
                try (PreparedStatement waitlist = connection.prepareStatement("SELECT appointment_id FROM appointments WHERE doctor_id=? AND status='WAITLISTED' AND appointment_time<=? ORDER BY created_at, appointment_id LIMIT 1 FOR UPDATE")) {
                    bind(waitlist, doctorId, availableTime);
                    try (ResultSet rs = waitlist.executeQuery()) { if (rs.next()) waitlistedId = rs.getLong(1); }
                }
                if (waitlistedId != 0) {
                    try (PreparedStatement promote = connection.prepareStatement(
                            "UPDATE appointments SET appointment_time=?, status='PENDING' WHERE appointment_id=? AND status='WAITLISTED'")) {
                        bind(promote, availableTime, waitlistedId);
                        promote.executeUpdate();
                    }
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally { connection.setAutoCommit(true); }
        }
    }

    public void updateAppointmentStatus(long appointmentId, String status) throws SQLException {
        updateAppointmentStatusInternal(appointmentId, status, null);
    }

    public void updateAppointmentStatusForDoctor(long doctorUserId, long appointmentId, String status) throws SQLException {
        updateAppointmentStatusInternal(appointmentId, status, doctorUserId);
    }

    private void updateAppointmentStatusInternal(long appointmentId, String status, Long doctorUserId) throws SQLException {
        requireAppointmentStatus(status);
        long doctorId;
        String prior;
        LocalDateTime appointmentTime;
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String sql = "SELECT a.doctor_id,a.appointment_time,a.status FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id WHERE a.appointment_id=?";
                if (doctorUserId != null) sql += " AND d.user_id=?";
                sql += " FOR UPDATE";
                try (PreparedStatement appointment = connection.prepareStatement(sql)) {
                    if (doctorUserId == null) bind(appointment, appointmentId);
                    else bind(appointment, appointmentId, doctorUserId);
                    try (ResultSet rs = appointment.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Appointment not found or not assigned to you.");
                        doctorId = rs.getLong("doctor_id");
                        appointmentTime = rs.getObject("appointment_time", LocalDateTime.class);
                        prior = rs.getString("status");
                    }
                }
                if (doctorUserId != null && !doctorStatusChangeAllowed(prior, status)) {
                    throw new IllegalArgumentException("This appointment status cannot be changed from " + prior + " to " + status + ".");
                }
                if (!prior.equals(status) && java.util.Set.of("PENDING", "CONFIRMED").contains(status)
                        && !java.util.Set.of("PENDING", "CONFIRMED").contains(prior)
                        && !overlappingAppointmentTimes(connection, doctorId, appointmentTime, appointmentId).isEmpty()) {
                    throw new IllegalArgumentException("This time is already assigned. Set the appointment to WAITLISTED or choose another time.");
                }
                try (PreparedStatement update = connection.prepareStatement("UPDATE appointments SET status=? WHERE appointment_id=?")) {
                    bind(update, status, appointmentId);
                    update.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
        if (!prior.equals(status) && java.util.Set.of("PENDING", "CONFIRMED").contains(prior)
                && java.util.Set.of("CANCELLED", "COMPLETED").contains(status)) {
            LocalDateTime releasedAt = "COMPLETED".equals(status) ? appointmentTime.plusMinutes(APPOINTMENT_DURATION_MINUTES) : appointmentTime;
            promoteNextWaitlistedAppointment(doctorId, releasedAt);
        }
    }

    private boolean doctorStatusChangeAllowed(String prior, String next) {
        java.util.Set<String> statuses = java.util.Set.of("PENDING", "CONFIRMED", "COMPLETED", "CANCELLED", "WAITLISTED");
        return statuses.contains(prior) && statuses.contains(next);
    }

    public void cancelAppointmentForPatient(long userId, long appointmentId) throws SQLException {
        Map<String, Object> before = query("SELECT a.doctor_id, a.appointment_time, a.status FROM appointments a JOIN patients p ON p.patient_id=a.patient_id WHERE a.appointment_id=? AND p.user_id=?", appointmentId, userId).stream().findFirst().orElse(null);
        int changed = update("UPDATE appointments a JOIN patients p ON p.patient_id=a.patient_id SET a.status='CANCELLED' WHERE a.appointment_id=? AND p.user_id=? AND a.appointment_time>NOW() AND a.status IN ('PENDING','CONFIRMED','WAITLISTED')", appointmentId, userId);
        if (changed == 0) throw new IllegalArgumentException("This appointment cannot be cancelled. Check its owner, time, and status.");
        if (before != null && !"WAITLISTED".equals(String.valueOf(before.get("status")))) promoteNextWaitlistedAppointment(((Number) before.get("doctor_id")).longValue(), (LocalDateTime) before.get("appointment_time"));
    }

    public boolean rescheduleAppointmentForPatient(long userId, long appointmentId, long doctorId, LocalDateTime requestedTime, String reason) throws SQLException {
        validateAppointmentSlot(requestedTime, reason);
        Map<String, Object> old = query("SELECT a.doctor_id, a.appointment_time FROM appointments a JOIN patients p ON p.patient_id=a.patient_id WHERE a.appointment_id=? AND p.user_id=? AND a.status IN ('PENDING','CONFIRMED')", appointmentId, userId).stream().findFirst().orElse(null);
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long patientId;
                try (PreparedStatement patient = connection.prepareStatement("SELECT patient_id FROM patients WHERE user_id=? FOR UPDATE")) {
                    bind(patient, userId);
                    try (ResultSet rs = patient.executeQuery()) { if (!rs.next()) throw new IllegalArgumentException("Patient profile not found."); patientId = rs.getLong(1); }
                }
                try (PreparedStatement appointment = connection.prepareStatement("SELECT status, appointment_time FROM appointments WHERE appointment_id=? AND patient_id=? FOR UPDATE")) {
                    bind(appointment, appointmentId, patientId);
                    try (ResultSet rs = appointment.executeQuery()) {
                        if (!rs.next() || !java.util.Set.of("PENDING", "CONFIRMED", "WAITLISTED").contains(rs.getString("status")) || !rs.getObject("appointment_time", LocalDateTime.class).isAfter(LocalDateTime.now())) {
                            throw new IllegalArgumentException("This appointment can no longer be rescheduled.");
                        }
                    }
                }
                try (PreparedStatement doctor = connection.prepareStatement("SELECT d.doctor_id, d.availability_notes,d.work_start,d.work_end FROM doctors d JOIN users u ON u.user_id=d.user_id LEFT JOIN departments dep ON dep.department_id=d.department_id WHERE d.doctor_id=? AND u.status='ACTIVE' AND (d.department_id IS NULL OR dep.active=TRUE) FOR UPDATE")) {
                    bind(doctor, doctorId);
                    try (ResultSet rs = doctor.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Selected doctor is not currently available.");
                        if ("On Leave".equalsIgnoreCase(rs.getString("availability_notes"))) throw new IllegalArgumentException("This doctor is currently on leave. Please choose another doctor or date.");
                        LocalTime start=rs.getTime("work_start").toLocalTime(), end=rs.getTime("work_end").toLocalTime();
                        if(requestedTime.toLocalTime().isBefore(start)||requestedTime.toLocalTime().plusMinutes(15).isAfter(end)) throw new IllegalArgumentException("Choose a time within the doctor's working hours.");
                    }
                }
                if(!overlappingAppointmentTimes(connection, doctorId, requestedTime, appointmentId).isEmpty()) throw new IllegalArgumentException("That appointment slot has just been booked. Choose another available time.");
                boolean waitlisted = false;
                try (PreparedStatement update = connection.prepareStatement("UPDATE appointments SET doctor_id=?, appointment_time=?, reason=?, status=? WHERE appointment_id=?")) {
                    bind(update, doctorId, requestedTime, reason.trim(), waitlisted ? "WAITLISTED" : "PENDING", appointmentId);
                    update.executeUpdate();
                }
                connection.commit();
                if (old != null && !"WAITLISTED".equals(String.valueOf(old.get("status")))) promoteNextWaitlistedAppointment(((Number) old.get("doctor_id")).longValue(), (LocalDateTime) old.get("appointment_time"));
                return waitlisted;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally { connection.setAutoCommit(true); }
        }
    }

    private void requireAppointmentStatus(String status) {
        if (!java.util.Set.of("PENDING", "CONFIRMED", "COMPLETED", "CANCELLED", "WAITLISTED").contains(status)) throw new IllegalArgumentException("Unsupported appointment status.");
    }

    public void updatePatientProfile(long userId, String fullName, String email, String phone, String dob, String gender, String bloodGroup, String address, String emergency) throws SQLException {
        if (userId <= 0 || fullName == null || fullName.isBlank() || fullName.length() > 120
                || email == null || email.isBlank() || email.length() > 160 || !email.contains("@")
                || (phone != null && phone.length() > 20) || (bloodGroup != null && bloodGroup.length() > 5)
                || (address != null && address.length() > 255) || (emergency != null && emergency.length() > 120)) {
            throw new IllegalArgumentException("Check your name, email, phone, blood group, address, and emergency contact.");
        }
        update("UPDATE users u JOIN patients p ON p.user_id=u.user_id SET u.full_name=?,u.email=?,u.phone=?,p.date_of_birth=?,p.gender=?,p.blood_group=?,p.address=?,p.emergency_contact=? WHERE u.user_id=? AND u.role='PATIENT'",
                fullName.trim(), email.trim().toLowerCase(), emptyToNull(phone), emptyToNull(dob), emptyToNull(gender), emptyToNull(bloodGroup), emptyToNull(address), emptyToNull(emergency), userId);
    }

    public void createMedicalRecord(long doctorId, long patientId, String diagnosis, String notes, String prescriptionNotes) throws SQLException {
        if (diagnosis == null || diagnosis.isBlank() || diagnosis.length() > 10000 || notes == null || notes.isBlank() || notes.length() > 10000 || prescriptionNotes == null || prescriptionNotes.isBlank() || prescriptionNotes.length() > 10000) throw new IllegalArgumentException("Diagnosis, treatment notes, and prescription notes are required.");
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement access = connection.prepareStatement("SELECT 1 FROM appointments WHERE doctor_id=? AND patient_id=? AND status IN ('CONFIRMED','COMPLETED') LIMIT 1 FOR UPDATE")) {
                bind(access, doctorId, patientId);
                try (ResultSet rs = access.executeQuery()) { if (!rs.next()) throw new IllegalArgumentException("You can record care only for a patient with an appointment assigned to you."); }
            }
            try (PreparedStatement record = connection.prepareStatement("INSERT INTO medical_records(patient_id, doctor_id, diagnosis, treatment_notes) VALUES(?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
                bind(record, patientId, doctorId, diagnosis, notes);
                record.executeUpdate();
                try (ResultSet keys = record.getGeneratedKeys()) {
                    if (keys.next()) {
                        try (PreparedStatement prescription = connection.prepareStatement("INSERT INTO prescriptions(record_id, notes) VALUES(?,?)")) {
                            bind(prescription, keys.getLong(1), prescriptionNotes);
                            prescription.executeUpdate();
                        }
                    }
                }
                connection.commit();
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    /** Saves clinician-authored care against an appointment assigned to the authenticated doctor. */
    public void createMedicalRecordForAppointment(long doctorUserId, long appointmentId, String diagnosis, String notes,
            String prescriptionNotes, String medicineName, String dosage, String frequency, String duration,
            String instructions) throws SQLException {
        if (diagnosis == null || diagnosis.isBlank() || diagnosis.length() > 10000
                || notes == null || notes.isBlank() || notes.length() > 10000
                || (prescriptionNotes != null && prescriptionNotes.length() > 10000)) {
            throw new IllegalArgumentException("Enter the clinician's assessment and care instructions. Prescription details are optional.");
        }
        boolean anyMedicineField = ConsultationInput.hasMedicine(medicineName, dosage, frequency, duration);
        ConsultationInput.validateMedicine(medicineName, dosage, frequency, duration);
        if ((medicineName != null && medicineName.length() > 160) || (dosage != null && dosage.length() > 80)
                || (frequency != null && frequency.length() > 80) || (duration != null && duration.length() > 80)
                || (instructions != null && instructions.length() > 255)) {
            throw new IllegalArgumentException("Check the prescription field lengths and try again.");
        }
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long doctorId;
                long patientId;
                try (PreparedStatement access = connection.prepareStatement("SELECT a.doctor_id,a.patient_id FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id WHERE d.user_id=? AND a.appointment_id=? AND a.status IN ('CONFIRMED','COMPLETED') FOR UPDATE")) {
                    bind(access, doctorUserId, appointmentId);
                    try (ResultSet rs = access.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("This appointment is not available for your consultation record.");
                        doctorId = rs.getLong("doctor_id");
                        patientId = rs.getLong("patient_id");
                    }
                }
                long recordId;
                try (PreparedStatement record = connection.prepareStatement("INSERT INTO medical_records(patient_id,doctor_id,appointment_id,diagnosis,treatment_notes) VALUES(?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
                    bind(record, patientId, doctorId, appointmentId, diagnosis.trim(), notes.trim());
                    record.executeUpdate();
                    try (ResultSet keys = record.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Consultation record was not created.");
                        recordId = keys.getLong(1);
                    }
                }
                if ((prescriptionNotes != null && !prescriptionNotes.isBlank()) || anyMedicineField) {
                    long prescriptionId;
                    try (PreparedStatement prescription = connection.prepareStatement("INSERT INTO prescriptions(record_id,notes) VALUES(?,?)", Statement.RETURN_GENERATED_KEYS)) {
                        bind(prescription, recordId, emptyToNull(prescriptionNotes));
                        prescription.executeUpdate();
                        try (ResultSet keys = prescription.getGeneratedKeys()) {
                            if (!keys.next()) throw new SQLException("Prescription record was not created.");
                            prescriptionId = keys.getLong(1);
                        }
                    }
                    if (anyMedicineField) {
                        try (PreparedStatement item = connection.prepareStatement("INSERT INTO prescription_items(prescription_id,medicine_name,dosage,frequency,duration,instructions) VALUES(?,?,?,?,?,?)")) {
                            bind(item, prescriptionId, medicineName.trim(), dosage.trim(), frequency.trim(), duration.trim(), emptyToNull(instructions));
                            item.executeUpdate();
                        }
                    }
                }
                update(connection, "INSERT INTO audit_logs(user_id,action,entity_name,entity_id,details) VALUES(?,?,?,?,?)",
                        doctorUserId, "CREATE", "MEDICAL_RECORD", recordId, "Consultation record saved for appointment " + appointmentId);
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally { connection.setAutoCommit(true); }
        }
    }

    public List<Map<String, Object>> consentedAssessmentsForDoctor(long doctorUserId) throws SQLException {
        return query("SELECT DISTINCT t.assessment_id,t.symptoms,t.duration,t.severity,t.warning_signs,t.urgency,t.guidance,t.created_at,u.full_name AS patient_name "
                + "FROM triage_assessments t JOIN patients p ON p.patient_id=t.patient_id JOIN users u ON u.user_id=p.user_id "
                + "WHERE t.consent_to_store=TRUE AND EXISTS (SELECT 1 FROM appointments a JOIN doctors d ON d.doctor_id=a.doctor_id WHERE a.patient_id=t.patient_id AND d.user_id=? AND a.status IN ('CONFIRMED','COMPLETED')) ORDER BY t.created_at DESC", doctorUserId);
    }

    public List<Map<String, Object>> clinicalRecordsForDoctor(long doctorUserId) throws SQLException {
        return query("SELECT mr.record_id,pr.prescription_id,mr.created_at,mr.diagnosis,mr.treatment_notes,pu.full_name AS patient_name,"
                + "pr.notes AS prescription_notes,pi.medicine_name,pi.dosage,pi.frequency,pi.duration,pi.instructions "
                + "FROM medical_records mr JOIN doctors d ON d.doctor_id=mr.doctor_id JOIN patients p ON p.patient_id=mr.patient_id JOIN users pu ON pu.user_id=p.user_id "
                + "LEFT JOIN prescriptions pr ON pr.record_id=mr.record_id AND pr.deleted_at IS NULL "
                + "LEFT JOIN prescription_items pi ON pi.item_id=(SELECT MIN(pi2.item_id) FROM prescription_items pi2 WHERE pi2.prescription_id=pr.prescription_id) "
                + "WHERE d.user_id=? AND mr.deleted_at IS NULL ORDER BY mr.created_at DESC,pr.prescription_id", doctorUserId);
    }

    public void updateMedicalRecordForDoctor(long doctorUserId, long recordId, String diagnosis, String notes) throws SQLException {
        if (diagnosis == null || diagnosis.isBlank() || diagnosis.length() > 10000 || notes == null || notes.isBlank() || notes.length() > 10000)
            throw new IllegalArgumentException("Enter the assessment and care notes (up to 10,000 characters each).");
        try (Connection c = DatabaseUtil.getConnection()) {
            c.setAutoCommit(false);
            try {
                int changed = update(c, "UPDATE medical_records mr JOIN doctors d ON d.doctor_id=mr.doctor_id SET mr.diagnosis=?,mr.treatment_notes=?,mr.updated_at=CURRENT_TIMESTAMP WHERE mr.record_id=? AND d.user_id=? AND mr.deleted_at IS NULL",
                        diagnosis.trim(), notes.trim(), recordId, doctorUserId);
                if (changed != 1) throw new IllegalArgumentException("This record is not available in your doctor account.");
                update(c, "INSERT INTO audit_logs(user_id,action,entity_name,entity_id,details) VALUES(?,?,?,?,?)", doctorUserId, "UPDATE", "MEDICAL_RECORD", recordId, "Doctor updated a consultation record");
                c.commit();
            } catch (SQLException | RuntimeException ex) { c.rollback(); throw ex; }
            finally { c.setAutoCommit(true); }
        }
    }

    public void deleteMedicalRecordForDoctor(long doctorUserId, long recordId) throws SQLException {
        try (Connection c = DatabaseUtil.getConnection()) {
            c.setAutoCommit(false);
            try {
                int changed = update(c, "UPDATE medical_records mr JOIN doctors d ON d.doctor_id=mr.doctor_id SET mr.deleted_at=CURRENT_TIMESTAMP,mr.deleted_by_user_id=? WHERE mr.record_id=? AND d.user_id=? AND mr.deleted_at IS NULL",
                        doctorUserId, recordId, doctorUserId);
                if (changed != 1) throw new IllegalArgumentException("This record is not available in your doctor account.");
                update(c, "UPDATE prescriptions SET deleted_at=CURRENT_TIMESTAMP,deleted_by_user_id=? WHERE record_id=? AND deleted_at IS NULL", doctorUserId, recordId);
                update(c, "INSERT INTO audit_logs(user_id,action,entity_name,entity_id,details) VALUES(?,?,?,?,?)", doctorUserId, "DELETE", "MEDICAL_RECORD", recordId, "Doctor removed consultation from active patient history; audit copy retained");
                c.commit();
            } catch (SQLException | RuntimeException ex) { c.rollback(); throw ex; }
            finally { c.setAutoCommit(true); }
        }
    }

    public void updatePrescriptionForDoctor(long doctorUserId, long prescriptionId, String notes, String medicineName,
            String dosage, String frequency, String duration, String instructions) throws SQLException {
        if (notes != null && notes.length() > 10000) throw new IllegalArgumentException("Prescription notes must be 10,000 characters or fewer.");
        ConsultationInput.validateMedicine(medicineName, dosage, frequency, duration);
        if ((medicineName != null && medicineName.length() > 160) || (dosage != null && dosage.length() > 80)
                || (frequency != null && frequency.length() > 80) || (duration != null && duration.length() > 80)
                || (instructions != null && instructions.length() > 255)) throw new IllegalArgumentException("Check prescription field lengths and try again.");
        try (Connection c = DatabaseUtil.getConnection()) {
            c.setAutoCommit(false);
            try {
                long recordId;
                try (PreparedStatement p = c.prepareStatement("SELECT mr.record_id FROM prescriptions pr JOIN medical_records mr ON mr.record_id=pr.record_id JOIN doctors d ON d.doctor_id=mr.doctor_id WHERE pr.prescription_id=? AND d.user_id=? AND pr.deleted_at IS NULL AND mr.deleted_at IS NULL FOR UPDATE")) {
                    bind(p, prescriptionId, doctorUserId);
                    try (ResultSet rs = p.executeQuery()) { if (!rs.next()) throw new IllegalArgumentException("This prescription is not available in your doctor account."); recordId = rs.getLong(1); }
                }
                update(c, "UPDATE prescriptions SET notes=? WHERE prescription_id=? AND deleted_at IS NULL", emptyToNull(notes), prescriptionId);
                List<Object> itemIds = new ArrayList<>();
                try (PreparedStatement p = c.prepareStatement("SELECT item_id FROM prescription_items WHERE prescription_id=? ORDER BY item_id")) {
                    p.setLong(1, prescriptionId);
                    try (ResultSet rs = p.executeQuery()) { while (rs.next()) itemIds.add(rs.getLong(1)); }
                }
                boolean hasMedicine = ConsultationInput.hasMedicine(medicineName, dosage, frequency, duration);
                if (hasMedicine && !itemIds.isEmpty()) {
                    update(c, "UPDATE prescription_items SET medicine_name=?,dosage=?,frequency=?,duration=?,instructions=? WHERE item_id=?",
                            medicineName.trim(), dosage.trim(), frequency.trim(), duration.trim(), emptyToNull(instructions), itemIds.get(0));
                } else if (hasMedicine) {
                    update(c, "INSERT INTO prescription_items(prescription_id,medicine_name,dosage,frequency,duration,instructions) VALUES(?,?,?,?,?,?)",
                            prescriptionId, medicineName.trim(), dosage.trim(), frequency.trim(), duration.trim(), emptyToNull(instructions));
                } else if (!itemIds.isEmpty()) {
                    throw new IllegalArgumentException("Keep the existing medicine details or use Delete prescription to remove the prescription.");
                }
                update(c, "INSERT INTO audit_logs(user_id,action,entity_name,entity_id,details) VALUES(?,?,?,?,?)", doctorUserId, "UPDATE", "PRESCRIPTION", prescriptionId, "Doctor updated prescription on record " + recordId);
                c.commit();
            } catch (SQLException | RuntimeException ex) { c.rollback(); throw ex; }
            finally { c.setAutoCommit(true); }
        }
    }

    public void deletePrescriptionForDoctor(long doctorUserId, long prescriptionId) throws SQLException {
        try (Connection c = DatabaseUtil.getConnection()) {
            c.setAutoCommit(false);
            try {
                int changed = update(c, "UPDATE prescriptions pr JOIN medical_records mr ON mr.record_id=pr.record_id JOIN doctors d ON d.doctor_id=mr.doctor_id SET pr.deleted_at=CURRENT_TIMESTAMP,pr.deleted_by_user_id=? WHERE pr.prescription_id=? AND d.user_id=? AND pr.deleted_at IS NULL AND mr.deleted_at IS NULL",
                        doctorUserId, prescriptionId, doctorUserId);
                if (changed != 1) throw new IllegalArgumentException("This prescription is not available in your doctor account.");
                update(c, "INSERT INTO audit_logs(user_id,action,entity_name,entity_id,details) VALUES(?,?,?,?,?)", doctorUserId, "DELETE", "PRESCRIPTION", prescriptionId, "Doctor removed prescription from active patient history; audit copy retained");
                c.commit();
            } catch (SQLException | RuntimeException ex) { c.rollback(); throw ex; }
            finally { c.setAutoCommit(true); }
        }
    }

    public void saveReport(long patientId, long userId, String fileName, String storedFileName, String contentType, long fileSize, String summary) throws SQLException {
        insert("INSERT INTO medical_reports(patient_id, uploaded_by_user_id, file_name, stored_file_name, content_type, file_size, analysis_summary) VALUES(?,?,?,?,?,?,?)", patientId, userId, fileName, storedFileName, contentType, fileSize, summary);
    }

    public void saveTriage(long patientId, String symptoms, String duration, int severity, String warningSigns, String urgency, String guidance, boolean consent) throws SQLException {
        if (consent) {
            insert("INSERT INTO triage_assessments(patient_id, symptoms, duration, severity, warning_signs, urgency, guidance, consent_to_store) VALUES(?,?,?,?,?,?,?,TRUE)", patientId, symptoms, duration, severity, warningSigns, urgency, guidance);
        }
    }

    public List<Map<String, Object>> triageForPatient(long patientId) throws SQLException {
        return query("SELECT assessment_id, symptoms, duration, severity, warning_signs, urgency, guidance, manager_status, recommended_specialties, DATE_FORMAT(created_at,'%d %b %Y, %h:%i:%s %p') AS created_at FROM triage_assessments WHERE patient_id=? ORDER BY created_at DESC", patientId);
    }

    public List<Map<String, Object>> recommendedDoctors(List<String> specialties) throws SQLException {
        if (specialties == null || specialties.isEmpty()) return List.of();
        List<Map<String, Object>> candidates = recommendationService.eligibleDoctorMatches(query(
                "SELECT d.doctor_id,u.user_id,u.role,u.status,d.department_id,dp.active AS department_active,"
                        + "u.full_name,d.specialization,d.qualification,d.availability_notes,dp.name AS department "
                        + "FROM doctors d JOIN users u ON u.user_id=d.user_id "
                        + "LEFT JOIN departments dp ON dp.department_id=d.department_id ORDER BY u.full_name"), specialties);
        for (Map<String, Object> doctor : candidates) {
            doctor.put("recommendation_rank", recommendationService.specialtyRank(
                    String.valueOf(doctor.get("specialization")), specialties));
            doctor.put("next_available_slot", nextAvailableSlot(((Number) doctor.get("doctor_id")).longValue()));
        }
        candidates.sort(java.util.Comparator
                .comparingInt((Map<String, Object> d) -> ((Number) d.get("recommendation_rank")).intValue())
                .thenComparing(d -> d.get("next_available_slot") == null));
        return candidates;
    }

    private LocalDateTime nextAvailableSlot(long doctorId) throws SQLException {
        java.time.LocalDate today = java.time.LocalDate.now();
        for (int day = 0; day <= 14; day++) {
            java.time.LocalDate date = today.plusDays(day);
            List<LocalTime> slots = availableAppointmentSlots(doctorId, date);
            if (!slots.isEmpty()) return LocalDateTime.of(date, slots.get(0));
        }
        return null;
    }

    public List<Map<String, Object>> adminTriageAssessments(String search, String status, String from, String to, String department) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT t.assessment_id,t.symptoms,t.duration,t.severity,t.urgency,t.guidance,t.manager_status,t.recommended_specialties,t.created_at,u.full_name AS patient_name,COALESCE(GROUP_CONCAT(DISTINCT dp.name ORDER BY dp.name SEPARATOR ', '),'') AS department FROM triage_assessments t JOIN patients p ON p.patient_id=t.patient_id JOIN users u ON u.user_id=p.user_id LEFT JOIN doctors d ON FIND_IN_SET(d.specialization,REPLACE(t.recommended_specialties,', ',',')) LEFT JOIN departments dp ON dp.department_id=d.department_id WHERE t.consent_to_store=TRUE");
        List<Object> params = new ArrayList<>();
        if (search != null && !search.isBlank()) { sql.append(" AND (u.full_name LIKE ? OR t.symptoms LIKE ?)"); params.add("%"+search.trim()+"%"); params.add("%"+search.trim()+"%"); }
        if (status != null && !status.isBlank() && Set.of("PENDING","REVIEWED","APPOINTMENT_BOOKED","CLOSED").contains(status)) { sql.append(" AND t.manager_status=?"); params.add(status); }
        if (from != null && !from.isBlank()) { sql.append(" AND DATE(t.created_at)>=?"); params.add(java.sql.Date.valueOf(java.time.LocalDate.parse(from))); }
        if (to != null && !to.isBlank()) { sql.append(" AND DATE(t.created_at)<=?"); params.add(java.sql.Date.valueOf(java.time.LocalDate.parse(to))); }
        sql.append(" GROUP BY t.assessment_id");
        if (department != null && !department.isBlank()) { sql.append(" HAVING department LIKE ?"); params.add("%"+department.trim()+"%"); }
        sql.append(" ORDER BY t.created_at DESC LIMIT 300");
        return query(sql.toString(), params.toArray());
    }

    public Map<String, Long> triageStats() throws SQLException {
        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("consultations", scalar("SELECT COUNT(*) FROM triage_assessments WHERE consent_to_store=TRUE"));
        stats.put("symptomAssessments", scalar("SELECT COUNT(*) FROM triage_assessments WHERE consent_to_store=TRUE"));
        stats.put("recommendations", scalar("SELECT COUNT(*) FROM triage_assessments WHERE consent_to_store=TRUE AND recommended_specialties IS NOT NULL AND recommended_specialties<>''"));
        stats.put("pending", scalar("SELECT COUNT(*) FROM triage_assessments WHERE consent_to_store=TRUE AND manager_status='PENDING'"));
        return stats;
    }

    public List<Map<String, Object>> symptomMappings() throws SQLException {
        return query("SELECT mapping_id,symptom_keyword,specialty,active FROM symptom_specialty_mappings ORDER BY specialty,symptom_keyword");
    }

    public List<Map<String, Object>> activeSymptomMappings() throws SQLException {
        return query("SELECT symptom_keyword,specialty,active FROM symptom_specialty_mappings WHERE active=TRUE ORDER BY specialty,symptom_keyword");
    }

    public boolean triageRecommendationsEnabled() throws SQLException {
        return scalar("SELECT enabled FROM ai_manager_config WHERE config_key='symptom_recommendations'") == 1;
    }

    public void setTriageRecommendationsEnabled(boolean enabled) throws SQLException {
        update("UPDATE ai_manager_config SET enabled=? WHERE config_key='symptom_recommendations'", enabled);
    }

    public void setTriageRecommendationsEnabled(boolean enabled, long adminUserId) throws SQLException {
        setTriageRecommendationsEnabled(enabled);
        update("INSERT INTO audit_logs(user_id,action,entity_name,details) VALUES(?,?,?,?)", adminUserId, "UPDATE", "AI_MANAGER_CONFIG", "Symptom recommendations " + (enabled ? "enabled" : "disabled"));
    }

    public void saveSymptomMapping(String keyword, String specialty) throws SQLException {
        if (keyword == null || keyword.isBlank() || keyword.length() > 100 || specialty == null || specialty.isBlank() || specialty.length() > 120)
            throw new IllegalArgumentException("Enter a symptom keyword and specialty (up to 100 and 120 characters).");
        try { insert("INSERT INTO symptom_specialty_mappings(symptom_keyword,specialty,active) VALUES(?,?,TRUE)", keyword.trim().toLowerCase(java.util.Locale.ROOT), specialty.trim()); }
        catch (SQLException ex) { if (ex.getErrorCode() == 1062) throw new IllegalArgumentException("This symptom-to-specialty mapping already exists."); throw ex; }
    }

    public void setSymptomMappingActive(long mappingId, boolean active) throws SQLException {
        if (update("UPDATE symptom_specialty_mappings SET active=? WHERE mapping_id=?", active, mappingId) != 1) throw new IllegalArgumentException("Symptom mapping not found.");
    }

    public void setSymptomMappingActive(long mappingId, boolean active, long adminUserId) throws SQLException {
        setSymptomMappingActive(mappingId, active);
        update("INSERT INTO audit_logs(user_id,action,entity_name,entity_id,details) VALUES(?,?,?,?,?)", adminUserId, "UPDATE", "SYMPTOM_MAPPING", mappingId, "Mapping " + (active ? "enabled" : "disabled"));
    }

    public void saveSymptomMapping(String keyword, String specialty, long adminUserId) throws SQLException {
        saveSymptomMapping(keyword, specialty);
        update("INSERT INTO audit_logs(user_id,action,entity_name,details) VALUES(?,?,?,?)", adminUserId, "CREATE", "SYMPTOM_MAPPING", "Mapping added: " + keyword.trim() + " → " + specialty.trim());
    }

    public void updateTriageStatus(long assessmentId, String status, long adminUserId) throws SQLException {
        String normalizedStatus = TriageReviewStatus.normalize(status);
        int updated = update("UPDATE triage_assessments SET manager_status=? WHERE assessment_id=? AND consent_to_store=TRUE", normalizedStatus, assessmentId);
        if (updated != 1) throw new IllegalArgumentException("Assessment not found or not available for review.");
        update("INSERT INTO audit_logs(user_id,action,entity_name,entity_id,details) VALUES(?,?,?,?,?)", adminUserId, "UPDATE", "TRIAGE_ASSESSMENT", assessmentId, "Review status changed to " + normalizedStatus);
    }

    public void saveTriage(long patientId, String symptoms, String duration, int severity, String warningSigns, String urgency, String guidance, boolean consent, List<String> specialties) throws SQLException {
        if (!consent) return;
        String suggestions = String.join(", ", specialties);
        insert("INSERT INTO triage_assessments(patient_id,symptoms,duration,severity,warning_signs,urgency,guidance,consent_to_store,recommended_specialties,manager_status) VALUES(?,?,?,?,?,?,?,TRUE,?,'PENDING')",
                patientId, symptoms, duration, severity, warningSigns, urgency, guidance, suggestions);
    }

    public void saveChat(long userId, String message, String response) throws SQLException {
        insert("INSERT INTO chatbot_conversations(user_id, user_message, bot_response) VALUES(?,?,?)", userId, message, response);
    }

    public List<Map<String, Object>> chatForUser(long userId, String search) throws SQLException {
        if (search == null || search.isBlank()) {
            return query("SELECT conversation_id, user_message, bot_response, created_at FROM chatbot_conversations WHERE user_id=? ORDER BY created_at DESC LIMIT 10", userId);
        }
        return query("SELECT conversation_id, user_message, bot_response, created_at FROM chatbot_conversations WHERE user_id=? AND (user_message LIKE ? OR bot_response LIKE ?) ORDER BY created_at DESC LIMIT 100", userId, "%" + search.trim() + "%", "%" + search.trim() + "%");
    }

    public void updateChat(long userId, long conversationId, String message, String response) throws SQLException {
        if (message == null || message.isBlank() || message.length() > 1000) throw new IllegalArgumentException("Enter a message up to 1,000 characters.");
        if (scalar("SELECT COUNT(*) FROM chatbot_conversations WHERE conversation_id=? AND user_id=?", conversationId, userId) == 0) throw new IllegalArgumentException("Chat entry not found.");
        update("UPDATE chatbot_conversations SET user_message=?, bot_response=? WHERE conversation_id=? AND user_id=?", message.trim(), response, conversationId, userId);
    }

    public void deleteChat(long userId, long conversationId) throws SQLException {
        int changed = update("DELETE FROM chatbot_conversations WHERE conversation_id=? AND user_id=?", conversationId, userId);
        if (changed == 0) throw new IllegalArgumentException("Chat entry not found.");
    }

    public void addBed(String number, String ward, long departmentId, String type, String status) throws SQLException {
        if (number == null || number.isBlank() || number.length() > 40 || ward == null || ward.isBlank() || ward.length() > 80 || type == null || type.isBlank() || type.length() > 60 || !java.util.Set.of("FREE", "MAINTENANCE").contains(status)) throw new IllegalArgumentException("Enter valid bed details. New beds can start as FREE or MAINTENANCE.");
        insert("INSERT INTO beds(bed_number, ward, department_id, bed_type, status) VALUES(?,?,?,?,?)", number.trim(), ward.trim(), departmentId == 0 ? null : departmentId, type.trim(), status);
    }

    public void changeBedStatus(long bedId, String status, long userId, String reason) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String oldStatus = null;
                try (PreparedStatement lock = connection.prepareStatement("SELECT status FROM beds WHERE bed_id=? FOR UPDATE")) {
                    bind(lock, bedId);
                    try (ResultSet rs = lock.executeQuery()) {
                        if (rs.next()) {
                            oldStatus = rs.getString(1);
                        }
                    }
                }
                if (oldStatus == null) throw new SQLException("Bed not found.");
                if (!java.util.Set.of("FREE", "MAINTENANCE").contains(oldStatus) || !java.util.Set.of("FREE", "MAINTENANCE").contains(status) || oldStatus.equals(status)) {
                    throw new SQLException("Only FREE and MAINTENANCE beds can be switched manually. Use admission and discharge to manage occupied beds.");
                }
                if ("FREE".equals(status)) {
                    try (PreparedStatement active = connection.prepareStatement("SELECT COUNT(*) FROM admissions WHERE bed_id=? AND status='ACTIVE'")) {
                        bind(active, bedId);
                        try (ResultSet rs = active.executeQuery()) {
                            if (rs.next() && rs.getLong(1) > 0) {
                                throw new SQLException("Cannot free a bed with an active admission.");
                            }
                        }
                    }
                }
                try (PreparedStatement update = connection.prepareStatement("UPDATE beds SET status=? WHERE bed_id=?")) {
                    bind(update, status, bedId);
                    update.executeUpdate();
                }
                try (PreparedStatement history = connection.prepareStatement("INSERT INTO bed_status_history(bed_id, old_status, new_status, changed_by_user_id, reason) VALUES(?,?,?,?,?)")) {
                    bind(history, bedId, oldStatus, status, userId, reason);
                    history.executeUpdate();
                }
                connection.commit();
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public void allocateBed(long bedId, long patientId, long userId) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String status = null;
                try (PreparedStatement lock = connection.prepareStatement("SELECT status FROM beds WHERE bed_id=? FOR UPDATE")) {
                    bind(lock, bedId);
                    try (ResultSet rs = lock.executeQuery()) {
                        if (rs.next()) {
                            status = rs.getString(1);
                        }
                    }
                }
                if (!"FREE".equals(status)) {
                    throw new SQLException("Bed is not available.");
                }
                try (PreparedStatement patient = connection.prepareStatement("SELECT patient_id FROM patients WHERE patient_id=? FOR UPDATE")) {
                    bind(patient, patientId);
                    try (ResultSet rs = patient.executeQuery()) { if (!rs.next()) throw new SQLException("Patient not found."); }
                }
                try (PreparedStatement duplicate = connection.prepareStatement("SELECT COUNT(*) FROM admissions WHERE patient_id=? AND status='ACTIVE'")) {
                    bind(duplicate, patientId);
                    try (ResultSet rs = duplicate.executeQuery()) {
                        if (rs.next() && rs.getLong(1) > 0) {
                            throw new SQLException("Patient already has an active admission.");
                        }
                    }
                }
                try (PreparedStatement admission = connection.prepareStatement("INSERT INTO admissions(patient_id, bed_id, admitted_by_user_id, status) VALUES(?,?,?,'ACTIVE')")) {
                    bind(admission, patientId, bedId, userId);
                    admission.executeUpdate();
                }
                try (PreparedStatement bed = connection.prepareStatement("UPDATE beds SET status='OCCUPIED' WHERE bed_id=?")) {
                    bind(bed, bedId);
                    bed.executeUpdate();
                }
                try (PreparedStatement history = connection.prepareStatement("INSERT INTO bed_status_history(bed_id, old_status, new_status, changed_by_user_id, reason) VALUES(?,'FREE','OCCUPIED',?,'Bed allocated')")) {
                    bind(history, bedId, userId);
                    history.executeUpdate();
                }
                connection.commit();
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public void discharge(long admissionId, long userId) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long bedId = 0;
                try (PreparedStatement lock = connection.prepareStatement("SELECT bed_id FROM admissions WHERE admission_id=? AND status='ACTIVE' FOR UPDATE")) {
                    bind(lock, admissionId);
                    try (ResultSet rs = lock.executeQuery()) {
                        if (rs.next()) {
                            bedId = rs.getLong(1);
                        }
                    }
                }
                if (bedId == 0) {
                    throw new SQLException("Active admission not found.");
                }
                try (PreparedStatement bedLock = connection.prepareStatement("SELECT status FROM beds WHERE bed_id=? FOR UPDATE")) {
                    bind(bedLock, bedId);
                    try (ResultSet rs = bedLock.executeQuery()) { if (!rs.next() || !"OCCUPIED".equals(rs.getString(1))) throw new SQLException("Admission bed is not marked occupied."); }
                }
                try (PreparedStatement admission = connection.prepareStatement("UPDATE admissions SET status='DISCHARGED', discharged_at=NOW() WHERE admission_id=?")) {
                    bind(admission, admissionId);
                    admission.executeUpdate();
                }
                try (PreparedStatement bed = connection.prepareStatement("UPDATE beds SET status='FREE' WHERE bed_id=?")) {
                    bind(bed, bedId);
                    bed.executeUpdate();
                }
                try (PreparedStatement history = connection.prepareStatement("INSERT INTO bed_status_history(bed_id, old_status, new_status, changed_by_user_id, reason) VALUES(?,'OCCUPIED','FREE',?,'Patient discharged')")) {
                    bind(history, bedId, userId);
                    history.executeUpdate();
                }
                connection.commit();
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    public List<Map<String, Object>> activeAdmissions() throws SQLException {
        return query("SELECT ad.admission_id, ad.admitted_at, b.bed_number, u.full_name AS patient_name FROM admissions ad JOIN beds b ON b.bed_id=ad.bed_id JOIN patients p ON p.patient_id=ad.patient_id JOIN users u ON u.user_id=p.user_id WHERE ad.status='ACTIVE' ORDER BY ad.admitted_at DESC");
    }

    private void bind(PreparedStatement statement, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            statement.setObject(i + 1, params[i]);
        }
    }

    private String normalizeDoctorRegistrationPhone(String phone) {
        if (phone == null || phone.isBlank()) return null;
        String compact = phone.trim().replaceAll("[\\s().-]", "");
        if (compact.matches("\\+[1-9][0-9]{7,14}")) return compact;
        if (compact.startsWith("+")) compact = compact.substring(1);
        if (!compact.matches("[0-9]{1,20}")) return null;
        if (compact.matches("0[0-9]{10}")) compact = compact.substring(1);
        if (compact.matches("[0-9]{10}")) return "+91" + compact;
        if (compact.matches("91[0-9]{10}")) return "+" + compact;
        return compact;
    }

    private String normalizeNursingRegistrationPhone(String phone) {
        if (phone == null || phone.isBlank()) return null;
        String compact = phone.trim().replaceAll("[\\s().-]", "");
        boolean hasPlus = compact.startsWith("+");
        if (hasPlus) compact = compact.substring(1);
        if (!compact.matches("[0-9]{7,15}")) return null;
        return hasPlus ? "+" + compact : compact;
    }

    private String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
