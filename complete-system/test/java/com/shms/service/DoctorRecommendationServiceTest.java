package com.shms.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DoctorRecommendationServiceTest {
    private final DoctorRecommendationService service = new DoctorRecommendationService();

    @Test
    void specialtyMatchingTrimsWhitespaceAndIgnoresCase() {
        assertTrue(service.matchesSpecialty("  dErMaToLoGy  ", List.of(" Dermatology ")));
    }

    @Test
    void usesAllMatchingActiveMappingsWithoutInventingFallbackSpecialties() {
        List<Map<String, Object>> mappings = List.of(
                mapping("rash", " dermatology ", true),
                mapping("itching", "Dermatology", true),
                mapping("itch", "General Medicine", true),
                mapping("skin", "Cardiology", false));
        assertEquals(List.of("dermatology", "General Medicine"), service.specialties("Skin rash and itching", mappings));
        assertEquals(List.of(), service.specialties("skin rash", List.of(mapping("skin", "Cardiology", false))));
        assertEquals(List.of(), service.specialties("skin rash", List.of()));
    }

    @Test
    void internalMedicineMatchesGeneralMedicineNaming() {
        assertTrue(service.matchesSpecialty("Internal   Medicine", List.of("General Medicine")));
    }

    @Test
    void returnsEligibleDoctorsFromEitherRecommendedSpecialty() {
        List<Map<String, Object>> doctors = new ArrayList<>(List.of(
                doctor(1, " Dermatology ", "ACTIVE", true, "Present"),
                doctor(2, "Internal Medicine", "ACTIVE", true, "Present"),
                doctor(3, "Dermatology", "INACTIVE", true, "Present"),
                doctor(4, "Dermatology", "ACTIVE", false, "Present"),
                doctor(5, "Dermatology", "ACTIVE", true, "On Leave")));

        List<Map<String, Object>> matches = service.eligibleDoctorMatches(
                doctors, List.of("Dermatology", "General Medicine"));

        assertEquals(List.of(1L, 2L), matches.stream().map(d -> d.get("doctor_id")).toList());
    }

    @Test
    void returnsDoctorsForOneMatchingSpecialtyInsteadOfRequiringEverySpecialty() {
        List<Map<String, Object>> matches = service.eligibleDoctorMatches(
                List.of(doctor(7, "Internal Medicine", "ACTIVE", true, "Present")),
                List.of("Dermatology", "General Medicine"));

        assertEquals(List.of(7L), matches.stream().map(d -> d.get("doctor_id")).toList());
    }

    @Test
    void returnsEmptyWhenNoEligibleDoctorMatches() {
        List<Map<String, Object>> matches = service.eligibleDoctorMatches(
                List.of(doctor(8, "Cardiology", "ACTIVE", true, "Present"),
                        doctor(9, "Dermatology", "INACTIVE", true, "Present")),
                List.of("Dermatology", "General Medicine"));

        assertTrue(matches.isEmpty());
        assertFalse(service.isEligibleDoctor(doctor(9, "Dermatology", "INACTIVE", true, "Present")));
    }

    private Map<String, Object> doctor(long id, String specialty, String status,
                                       boolean departmentActive, String availability) {
        Map<String, Object> doctor = new LinkedHashMap<>();
        doctor.put("doctor_id", id);
        doctor.put("role", "DOCTOR");
        doctor.put("status", status);
        doctor.put("department_id", 1L);
        doctor.put("department_active", departmentActive);
        doctor.put("specialization", specialty);
        doctor.put("availability_notes", availability);
        return doctor;
    }

    private Map<String, Object> mapping(String keyword, String specialty, boolean active) {
        Map<String, Object> mapping = new LinkedHashMap<>();
        mapping.put("symptom_keyword", keyword);
        mapping.put("specialty", specialty);
        mapping.put("active", active);
        return mapping;
    }
}
