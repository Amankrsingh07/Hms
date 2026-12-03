package com.shms.service;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TriageServiceTest {
    private final TriageService triage = new TriageService();

    @Test void anyExplicitEmergencyWarningSignReturnsEmergencyGuidance() {
        var result = triage.classify(1, Set.of("BREATHING"));
        assertEquals("EMERGENCY", result.urgency());
        assertTrue(result.guidance().contains("Do not wait"));
    }

    @Test void severityUsesDocumentedDeterministicBands() {
        assertEquals("LOW", triage.classify(1, Set.of()).urgency());
        assertEquals("MODERATE", triage.classify(4, Set.of()).urgency());
        assertEquals("HIGH", triage.classify(8, Set.of()).urgency());
    }

    @Test void rejectsInvalidSeverityAndUnknownWarningSigns() {
        assertThrows(IllegalArgumentException.class, () -> triage.classify(0, Set.of()));
        assertThrows(IllegalArgumentException.class, () -> triage.classify(5, Set.of("UNKNOWN")));
    }
}
