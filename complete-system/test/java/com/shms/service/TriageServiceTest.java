package com.shms.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TriageServiceTest {
    private final TriageService service = new TriageService();

    @Test void emergencyWarningsAlwaysTakePriority() {
        assertEquals("EMERGENCY", service.assess("mild headache", "chest pain", 1).getUrgency());
    }

    @Test void highSeverityIsEscalated() {
        assertEquals("HIGH", service.assess("pain", "", 8).getUrgency());
    }

    @Test void routineSymptomsRemainLowUrgency() {
        assertEquals("LOW", service.assess("mild tiredness", "", 2).getUrgency());
    }
}
