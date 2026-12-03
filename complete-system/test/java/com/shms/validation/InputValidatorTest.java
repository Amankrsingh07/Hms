package com.shms.validation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InputValidatorTest {
    @Test void validatesEmailAndRejectsBlankValues() {
        assertTrue(InputValidator.isValidEmail("patient@example.org"));
        assertFalse(InputValidator.isValidEmail("bad-address"));
        assertTrue(InputValidator.isBlank("  "));
    }

    @Test void enforcesPasswordLengthAndCharacterClasses() {
        assertTrue(InputValidator.isStrongPassword("Hospital9A"));
        assertFalse(InputValidator.isStrongPassword("weakpass"));
    }
}
