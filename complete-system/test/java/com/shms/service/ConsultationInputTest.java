package com.shms.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConsultationInputTest {
    @Test void combinesClinicianEnteredNotesAndKeepsNewlinesSafe() {
        String notes = ConsultationInput.notes("  Pain\u0000 for two days ", "No fever", "Return if worse", "One week", null);
        assertTrue(notes.contains("Chief complaint:\nPain for two days"));
        assertTrue(notes.contains("Clinical findings:\nNo fever"));
        assertTrue(notes.contains("Follow-up:\nOne week"));
    }

    @Test void requiresSomeConsultationContent() {
        assertThrows(IllegalArgumentException.class, () -> ConsultationInput.notes(" ", null, null, null, null));
    }

    @Test void structuredPrescriptionRequiresAllCoreFields() {
        assertThrows(IllegalArgumentException.class, () -> ConsultationInput.validateMedicine("Medicine", "500 mg", null, null));
        assertDoesNotThrow(() -> ConsultationInput.validateMedicine(null, null, null, null));
        assertDoesNotThrow(() -> ConsultationInput.validateMedicine("Medicine", "500 mg", "Twice daily", "5 days"));
    }
}
