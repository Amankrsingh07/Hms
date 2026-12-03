package com.shms.dao;

import com.shms.model.User;
import com.shms.model.User.Role;
import com.shms.util.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

public class UserDao {
    public Optional<User> findByEmail(String email) throws SQLException {
        String sql = "SELECT id,email,password_hash,role,active FROM users WHERE email=?";
        try (Connection c = Database.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public long createPatientUser(String email, String hash, String first, String last) throws SQLException {
        String userSql = "INSERT INTO users(email,password_hash,role) VALUES(?,?,'PATIENT')";
        String patientSql = "INSERT INTO patients(user_id,patient_number,first_name,last_name) VALUES(?,?,?,?)";
        try (Connection c = Database.getConnection()) {
            c.setAutoCommit(false);
            try (PreparedStatement user = c.prepareStatement(userSql, Statement.RETURN_GENERATED_KEYS)) {
                user.setString(1, email);
                user.setString(2, hash);
                user.executeUpdate();
                long userId;
                try (ResultSet keys = user.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("User insert did not return an id");
                    userId = keys.getLong(1);
                }
                String patientNumber = "PT-" + java.util.UUID.randomUUID().toString().substring(0, 12).toUpperCase();
                try (PreparedStatement patient = c.prepareStatement(patientSql)) {
                    patient.setLong(1, userId);
                    patient.setString(2, patientNumber);
                    patient.setString(3, first);
                    patient.setString(4, last);
                    patient.executeUpdate();
                }
                c.commit();
                return userId;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    private User map(ResultSet rs) throws SQLException {
        return new User(rs.getLong("id"), rs.getString("email"), rs.getString("password_hash"),
                Role.valueOf(rs.getString("role")), rs.getBoolean("active"));
    }
}
