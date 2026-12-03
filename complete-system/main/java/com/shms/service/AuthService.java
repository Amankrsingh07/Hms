package com.shms.service;

import com.shms.dao.UserDao;
import com.shms.model.User;
import com.shms.model.UserRole;
import com.shms.util.PasswordUtil;
import com.shms.validation.InputValidator;

import java.sql.SQLException;
import java.util.Optional;

public class AuthService {
    private final UserDao userDao = new UserDao();

    public Optional<User> login(String email, String password) throws SQLException {
        if (!InputValidator.isValidEmail(email) || InputValidator.isBlank(password)) {
            return Optional.empty();
        }
        Optional<User> user = userDao.findByEmail(email.trim().toLowerCase());
        if (user.isPresent()
                && "ACTIVE".equals(user.get().getStatus())
                && PasswordUtil.matches(password, user.get().getPasswordHash())) {
            return user;
        }
        return Optional.empty();
    }

    public long registerPatient(String fullName, String email, String phone, String password) throws SQLException {
        if (InputValidator.isBlank(fullName) || !InputValidator.isValidEmail(email) || !InputValidator.isStrongPassword(password)) {
            throw new IllegalArgumentException("Please enter a valid name, email, and strong password.");
        }
        if (userDao.findByEmail(email.trim().toLowerCase()).isPresent()) {
            throw new IllegalArgumentException("This email is already registered.");
        }
        User user = new User();
        user.setFullName(fullName.trim());
        user.setEmail(email.trim().toLowerCase());
        user.setPhone(phone);
        user.setRole(UserRole.PATIENT);
        user.setPasswordHash(PasswordUtil.hash(password));
        return userDao.createPatient(user);
    }
}
