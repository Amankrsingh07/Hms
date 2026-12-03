package com.shms.dao;

import com.shms.model.User;
import com.shms.model.UserRole;
import com.shms.util.DatabaseUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

public class UserDao {
    public boolean isActiveDoctor(long userId) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM users WHERE user_id=? AND role='DOCTOR' AND status='ACTIVE'")) {
            statement.setLong(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    public boolean isActiveNursingStaff(long userId) throws SQLException {
        try (Connection connection=DatabaseUtil.getConnection(); PreparedStatement statement=connection.prepareStatement("SELECT 1 FROM users u JOIN nursing_staff ns ON ns.user_id=u.user_id WHERE u.user_id=? AND u.role IN ('NURSE','PARAMEDICAL') AND u.status='ACTIVE'")) {
            statement.setLong(1,userId); try(ResultSet resultSet=statement.executeQuery()){return resultSet.next();}
        }
    }

    public Optional<User> findByEmail(String email) throws SQLException {
        String sql = "SELECT user_id, full_name, email, password_hash, role, phone, status, must_change_password, created_at FROM users WHERE email = ?";
        try (Connection connection = DatabaseUtil.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapUser(resultSet));
                }
                return Optional.empty();
            }
        }
    }

    public long create(User user) throws SQLException {
        String sql = "INSERT INTO users (full_name, email, password_hash, role, phone) VALUES (?, ?, ?, ?, ?)";
        try (Connection connection = DatabaseUtil.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, user.getFullName());
            statement.setString(2, user.getEmail());
            statement.setString(3, user.getPasswordHash());
            statement.setString(4, user.getRole().name());
            statement.setString(5, user.getPhone());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
                throw new SQLException("User created but no generated id returned.");
            }
        }
    }

    public void updatePasswordHash(long userId, String passwordHash) throws SQLException {
        try (Connection connection = DatabaseUtil.getConnection();
             PreparedStatement statement = connection.prepareStatement("UPDATE users SET password_hash=?,must_change_password=FALSE WHERE user_id=? AND status='ACTIVE'")) {
            statement.setString(1, passwordHash);
            statement.setLong(2, userId);
            if (statement.executeUpdate() != 1) throw new SQLException("Active account was not found.");
        }
    }

    public long createPatient(User user) throws SQLException {
        String userSql = "INSERT INTO users (full_name, email, password_hash, role, phone) VALUES (?, ?, ?, ?, ?)";
        try (Connection connection = DatabaseUtil.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long userId;
                try (PreparedStatement statement = connection.prepareStatement(userSql, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setString(1, user.getFullName());
                    statement.setString(2, user.getEmail());
                    statement.setString(3, user.getPasswordHash());
                    statement.setString(4, user.getRole().name());
                    statement.setString(5, user.getPhone());
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("User created but no generated id returned.");
                        }
                        userId = keys.getLong(1);
                    }
                }
                try (PreparedStatement statement = connection.prepareStatement("INSERT INTO patients(user_id) VALUES(?)")) {
                    statement.setLong(1, userId);
                    statement.executeUpdate();
                }
                connection.commit();
                return userId;
            } catch (SQLException | RuntimeException ex) {
                connection.rollback();
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    private User mapUser(ResultSet resultSet) throws SQLException {
        User user = new User();
        user.setUserId(resultSet.getLong("user_id"));
        user.setFullName(resultSet.getString("full_name"));
        user.setEmail(resultSet.getString("email"));
        user.setPasswordHash(resultSet.getString("password_hash"));
        user.setRole(UserRole.valueOf(resultSet.getString("role")));
        user.setPhone(resultSet.getString("phone"));
        user.setStatus(resultSet.getString("status"));
        user.setMustChangePassword(resultSet.getBoolean("must_change_password"));
        return user;
    }
}
