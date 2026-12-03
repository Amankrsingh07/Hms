package com.shms.service;

import com.shms.dao.UserDao;
import com.shms.model.User;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.mindrot.jbcrypt.BCrypt;

public class AuthService {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private final UserDao users;

    public AuthService() { this(new UserDao()); }
    public AuthService(UserDao users) { this.users = users; }

    public User login(String email, String password) throws SQLException {
        if (email == null || password == null) return null;
        Optional<User> candidate = users.findByEmail(email.trim().toLowerCase(Locale.ROOT));
        if (candidate.isEmpty()) return null;
        User user = candidate.get();
        return user.active() && BCrypt.checkpw(password, user.passwordHash()) ? user : null;
    }

    public void registerPatient(String email, String password, String firstName, String lastName) throws SQLException {
        String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        String first = cleanName(firstName);
        String last = cleanName(lastName);
        if (normalized.length() > 254 || !EMAIL.matcher(normalized).matches()) throw new IllegalArgumentException("Enter a valid email address.");
        if (password == null || password.length() < 12 || password.length() > 72) throw new IllegalArgumentException("Password must be 12 to 72 characters.");
        if (first.isBlank() || first.length() > 80 || last.isBlank() || last.length() > 80) throw new IllegalArgumentException("Enter a valid first and last name.");
        if (users.findByEmail(normalized).isPresent()) throw new IllegalArgumentException("An account with that email already exists.");
        users.createPatientUser(normalized, BCrypt.hashpw(password, BCrypt.gensalt(12)), first, last);
    }

    private String cleanName(String value) { return value == null ? "" : value.trim(); }
}
