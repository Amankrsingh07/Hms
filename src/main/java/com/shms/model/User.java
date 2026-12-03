package com.shms.model;

public record User(long id, String email, String passwordHash, Role role, boolean active) {
    public enum Role { PATIENT, DOCTOR, ADMIN }
}
