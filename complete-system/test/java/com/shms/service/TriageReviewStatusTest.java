package com.shms.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TriageReviewStatusTest {
    @Test
    void trimsAndCanonicalizesSubmittedStatus() {
        assertEquals("PENDING", TriageReviewStatus.normalize("  pending  "));
        assertEquals("REVIEWED", TriageReviewStatus.normalize(" reviewed "));
    }

    @Test
    void rejectsUnknownAndMissingStatus() {
        assertThrows(IllegalArgumentException.class, () -> TriageReviewStatus.normalize("APPROVED"));
        assertThrows(IllegalArgumentException.class, () -> TriageReviewStatus.normalize(null));
    }
}
