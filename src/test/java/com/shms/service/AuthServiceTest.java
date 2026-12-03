package com.shms.service;

import static org.junit.jupiter.api.Assertions.*;
import com.shms.dao.UserDao;
import com.shms.model.User;
import com.shms.model.User.Role;
import java.sql.SQLException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

class AuthServiceTest {
    @Test void acceptsValidPasswordAndRejectsInvalidPassword() throws Exception {
        String hash = BCrypt.hashpw("a-long-valid-password", BCrypt.gensalt(4));
        StubUsers users = new StubUsers(new User(7L, "patient@example.test", hash, Role.PATIENT, true));
        AuthService auth = new AuthService(users);
        assertEquals(7L, auth.login(" PATIENT@example.test ", "a-long-valid-password").id());
        assertNull(auth.login("patient@example.test", "wrong-password"));
        assertNull(auth.login("unknown@example.test", "a-long-valid-password"));
    }

    @Test void refusesInactiveAccounts() throws Exception {
        String hash = BCrypt.hashpw("a-long-valid-password", BCrypt.gensalt(4));
        AuthService auth = new AuthService(new StubUsers(new User(7L, "patient@example.test", hash, Role.PATIENT, false)));
        assertNull(auth.login("patient@example.test", "a-long-valid-password"));
    }

    @Test void validatesRegistrationBeforeWriting() {
        StubUsers users = new StubUsers(null);
        AuthService auth = new AuthService(users);
        assertThrows(IllegalArgumentException.class, () -> auth.registerPatient("not-an-email", "a-long-valid-password", "A", "Patient"));
        assertThrows(IllegalArgumentException.class, () -> auth.registerPatient("patient@example.test", "short", "A", "Patient"));
        assertEquals(0, users.created);
    }

    private static final class StubUsers extends UserDao {
        private final User existing;
        private int created;
        private StubUsers(User existing) { this.existing = existing; }
        @Override public Optional<User> findByEmail(String email) throws SQLException {
            return existing != null && existing.email().equals(email) ? Optional.of(existing) : Optional.empty();
        }
        @Override public long createPatientUser(String email, String hash, String first, String last) {
            created++;
            return created;
        }
    }
}
