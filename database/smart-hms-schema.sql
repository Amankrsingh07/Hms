CREATE DATABASE IF NOT EXISTS smart_hms
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE smart_hms;

CREATE TABLE IF NOT EXISTS users (
    user_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    full_name VARCHAR(120) NOT NULL,
    email VARCHAR(160) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role ENUM('PATIENT','DOCTOR','ADMIN','NURSE','PARAMEDICAL') NOT NULL,
    phone VARCHAR(20),
    status ENUM('ACTIVE','INACTIVE','PENDING_APPROVAL') NOT NULL DEFAULT 'ACTIVE',
    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS departments (
    department_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS patients (
    patient_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL UNIQUE,
    date_of_birth DATE,
    gender ENUM('MALE','FEMALE','OTHER'),
    blood_group VARCHAR(5),
    address VARCHAR(255),
    emergency_contact VARCHAR(120),
    CONSTRAINT fk_patients_user FOREIGN KEY (user_id) REFERENCES users(user_id)
);

CREATE TABLE IF NOT EXISTS doctors (
    doctor_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL UNIQUE,
    department_id BIGINT,
    specialization VARCHAR(120) NOT NULL,
    qualification VARCHAR(120),
    availability_notes VARCHAR(255),
    work_start TIME NOT NULL DEFAULT '09:00:00',
    work_end TIME NOT NULL DEFAULT '17:00:00',
    CONSTRAINT fk_doctors_user FOREIGN KEY (user_id) REFERENCES users(user_id),
    CONSTRAINT fk_doctors_department FOREIGN KEY (department_id) REFERENCES departments(department_id)
);

CREATE TABLE IF NOT EXISTS appointments (
    appointment_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    appointment_time DATETIME NOT NULL,
    reason VARCHAR(255),
    status ENUM('PENDING','CONFIRMED','COMPLETED','CANCELLED','WAITLISTED') NOT NULL DEFAULT 'PENDING',
    request_key CHAR(36) NULL UNIQUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_appointments_patient FOREIGN KEY (patient_id) REFERENCES patients(patient_id),
    CONSTRAINT fk_appointments_doctor FOREIGN KEY (doctor_id) REFERENCES doctors(doctor_id),
    INDEX idx_appointments_patient (patient_id),
    INDEX idx_appointments_doctor_time_status (doctor_id, appointment_time, status)
);

CREATE TABLE IF NOT EXISTS appointment_cancellation_requests (
    request_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    appointment_id BIGINT NOT NULL,
    patient_id BIGINT NOT NULL,
    reason VARCHAR(500),
    status ENUM('PENDING','APPROVED','REJECTED') NOT NULL DEFAULT 'PENDING',
    requested_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by BIGINT NULL,
    reviewed_at TIMESTAMP NULL,
    rejection_reason VARCHAR(500),
    pending_appointment_id BIGINT GENERATED ALWAYS AS (CASE WHEN status='PENDING' THEN appointment_id ELSE NULL END) STORED,
    CONSTRAINT fk_cancel_request_appointment FOREIGN KEY (appointment_id) REFERENCES appointments(appointment_id),
    CONSTRAINT fk_cancel_request_patient FOREIGN KEY (patient_id) REFERENCES patients(patient_id),
    CONSTRAINT fk_cancel_request_reviewer FOREIGN KEY (reviewed_by) REFERENCES users(user_id),
    UNIQUE KEY uq_one_pending_cancel (pending_appointment_id),
    INDEX idx_cancel_request_status_time (status, requested_at)
);

CREATE TABLE IF NOT EXISTS medical_records (
    record_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,
    appointment_id BIGINT,
    diagnosis TEXT,
    treatment_notes TEXT,
    deleted_at TIMESTAMP NULL,
    deleted_by_user_id BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_records_patient FOREIGN KEY (patient_id) REFERENCES patients(patient_id),
    CONSTRAINT fk_records_doctor FOREIGN KEY (doctor_id) REFERENCES doctors(doctor_id),
    CONSTRAINT fk_records_appointment FOREIGN KEY (appointment_id) REFERENCES appointments(appointment_id),
    CONSTRAINT fk_records_deleted_by FOREIGN KEY (deleted_by_user_id) REFERENCES users(user_id)
);

CREATE TABLE IF NOT EXISTS prescriptions (
    prescription_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    record_id BIGINT NOT NULL,
    notes TEXT,
    deleted_at TIMESTAMP NULL,
    deleted_by_user_id BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_prescriptions_record FOREIGN KEY (record_id) REFERENCES medical_records(record_id),
    CONSTRAINT fk_prescriptions_deleted_by FOREIGN KEY (deleted_by_user_id) REFERENCES users(user_id)
);

CREATE TABLE IF NOT EXISTS prescription_items (
    item_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    prescription_id BIGINT NOT NULL,
    medicine_name VARCHAR(160) NOT NULL,
    dosage VARCHAR(80) NOT NULL,
    frequency VARCHAR(80) NOT NULL,
    duration VARCHAR(80) NOT NULL,
    instructions VARCHAR(255),
    CONSTRAINT fk_prescription_items_prescription FOREIGN KEY (prescription_id) REFERENCES prescriptions(prescription_id)
);

CREATE TABLE IF NOT EXISTS medical_reports (
    report_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    patient_id BIGINT NOT NULL,
    uploaded_by_user_id BIGINT NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    stored_file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(80) NOT NULL,
    file_size BIGINT NOT NULL,
    analysis_summary TEXT,
    uploaded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_reports_patient FOREIGN KEY (patient_id) REFERENCES patients(patient_id),
    CONSTRAINT fk_reports_uploaded_by FOREIGN KEY (uploaded_by_user_id) REFERENCES users(user_id)
);

CREATE TABLE IF NOT EXISTS beds (
    bed_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    bed_number VARCHAR(40) NOT NULL UNIQUE,
    ward VARCHAR(80) NOT NULL,
    department_id BIGINT,
    bed_type VARCHAR(60) NOT NULL,
    status ENUM('FREE','OCCUPIED','MAINTENANCE') NOT NULL DEFAULT 'FREE',
    last_updated TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_beds_department FOREIGN KEY (department_id) REFERENCES departments(department_id),
    INDEX idx_beds_status (status)
);

CREATE TABLE IF NOT EXISTS admissions (
    admission_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    patient_id BIGINT NOT NULL,
    bed_id BIGINT NOT NULL,
    admitted_by_user_id BIGINT NOT NULL,
    admitted_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    discharged_at DATETIME NULL,
    status ENUM('ACTIVE','DISCHARGED') NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT fk_admissions_patient FOREIGN KEY (patient_id) REFERENCES patients(patient_id),
    CONSTRAINT fk_admissions_bed FOREIGN KEY (bed_id) REFERENCES beds(bed_id),
    CONSTRAINT fk_admissions_user FOREIGN KEY (admitted_by_user_id) REFERENCES users(user_id),
    INDEX idx_admissions_active (bed_id, status)
);

CREATE TABLE IF NOT EXISTS bed_status_history (
    history_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    bed_id BIGINT NOT NULL,
    old_status VARCHAR(20),
    new_status VARCHAR(20) NOT NULL,
    changed_by_user_id BIGINT,
    reason VARCHAR(255),
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_bed_history_bed FOREIGN KEY (bed_id) REFERENCES beds(bed_id),
    CONSTRAINT fk_bed_history_user FOREIGN KEY (changed_by_user_id) REFERENCES users(user_id)
);

CREATE TABLE IF NOT EXISTS triage_assessments (
    assessment_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    patient_id BIGINT NOT NULL,
    symptoms TEXT NOT NULL,
    duration VARCHAR(80),
    severity INT NOT NULL,
    warning_signs TEXT,
    urgency ENUM('LOW','MODERATE','HIGH','EMERGENCY') NOT NULL,
    guidance TEXT NOT NULL,
    consent_to_store BOOLEAN NOT NULL DEFAULT FALSE,
    recommended_specialties VARCHAR(500) NULL,
    manager_status ENUM('PENDING','REVIEWED','APPOINTMENT_BOOKED','CLOSED') NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_triage_patient FOREIGN KEY (patient_id) REFERENCES patients(patient_id)
);
CREATE INDEX idx_triage_manager_status_created ON triage_assessments(manager_status, created_at);

CREATE TABLE IF NOT EXISTS ai_manager_config (
    config_key VARCHAR(80) PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);
INSERT IGNORE INTO ai_manager_config(config_key,enabled) VALUES('symptom_recommendations',TRUE);
CREATE TABLE IF NOT EXISTS symptom_specialty_mappings (
    mapping_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    symptom_keyword VARCHAR(100) NOT NULL,
    specialty VARCHAR(120) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_symptom_specialty_keyword (symptom_keyword,specialty)
);
INSERT IGNORE INTO symptom_specialty_mappings(symptom_keyword,specialty) VALUES
('rash','Dermatology'),('itching','Dermatology'),('skin','Dermatology'),('tooth pain','Dentistry'),('gum','Dentistry'),('eye discomfort','Ophthalmology'),('vision','Ophthalmology'),('joint pain','Orthopedics'),('knee','Orthopedics'),('back pain','Orthopedics'),('stomach','Gastroenterology'),('digestive','Gastroenterology'),('abdominal','Gastroenterology'),('fever','General Medicine'),('cough','General Medicine'),('headache','General Medicine');

CREATE TABLE IF NOT EXISTS chatbot_conversations (
    conversation_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    user_message TEXT NOT NULL,
    bot_response TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_chatbot_user FOREIGN KEY (user_id) REFERENCES users(user_id)
);

CREATE TABLE IF NOT EXISTS audit_logs (
    audit_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT,
    action VARCHAR(120) NOT NULL,
    entity_name VARCHAR(80),
    entity_id BIGINT,
    details VARCHAR(500),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_audit_user FOREIGN KEY (user_id) REFERENCES users(user_id)
);
CREATE TABLE IF NOT EXISTS nursing_staff (
    user_id BIGINT PRIMARY KEY,
    staff_type ENUM('NURSE','PARAMEDICAL') NOT NULL DEFAULT 'NURSE',
    designation VARCHAR(120) NOT NULL,
    department_id BIGINT NULL,
    shift_name VARCHAR(40) NULL,
    availability_notes ENUM('Present','Unavailable','On Leave') NOT NULL DEFAULT 'Present',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_nursing_staff_user FOREIGN KEY (user_id) REFERENCES users(user_id),
    CONSTRAINT fk_nursing_staff_department FOREIGN KEY (department_id) REFERENCES departments(department_id)
);

CREATE TABLE IF NOT EXISTS nursing_attendance (
    attendance_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    attendance_date DATE NOT NULL,
    check_in TIME NULL,
    check_out TIME NULL,
    check_in_latitude DECIMAL(10,7) NULL,
    check_in_longitude DECIMAL(10,7) NULL,
    check_in_accuracy_m DECIMAL(10,2) NULL,
    check_out_latitude DECIMAL(10,7) NULL,
    check_out_longitude DECIMAL(10,7) NULL,
    check_out_accuracy_m DECIMAL(10,2) NULL,
    status ENUM('PRESENT','ABSENT','HALF_DAY','LEAVE') NOT NULL DEFAULT 'PRESENT',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_nursing_attendance_user FOREIGN KEY (user_id) REFERENCES users(user_id),
    UNIQUE KEY uq_nursing_attendance_user_date (user_id,attendance_date),
    INDEX idx_nursing_attendance_date_status (attendance_date,status)
);

CREATE TABLE IF NOT EXISTS app_settings (
    setting_key VARCHAR(120) PRIMARY KEY,
    setting_value VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS nursing_notes (
    nursing_note_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    admission_id BIGINT NOT NULL,
    nurse_user_id BIGINT NOT NULL,
    temperature_c DECIMAL(4,1) NULL,
    pulse_bpm SMALLINT UNSIGNED NULL,
    blood_pressure VARCHAR(20) NULL,
    oxygen_saturation DECIMAL(4,1) NULL,
    care_details TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_nursing_note_admission FOREIGN KEY (admission_id) REFERENCES admissions(admission_id),
    CONSTRAINT fk_nursing_note_user FOREIGN KEY (nurse_user_id) REFERENCES users(user_id),
    INDEX idx_nursing_notes_admission_time (admission_id, created_at)
);

CREATE TABLE IF NOT EXISTS nursing_assignments (
    assignment_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    admission_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    assigned_by BIGINT NOT NULL,
    assigned_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_nursing_assignment_admission FOREIGN KEY (admission_id) REFERENCES admissions(admission_id) ON DELETE CASCADE,
    CONSTRAINT fk_nursing_assignment_staff FOREIGN KEY (user_id) REFERENCES users(user_id),
    CONSTRAINT fk_nursing_assignment_admin FOREIGN KEY (assigned_by) REFERENCES users(user_id),
    UNIQUE KEY uq_nursing_assignment_admission (admission_id),
    INDEX idx_nursing_assignments_staff (user_id)
);

CREATE TABLE IF NOT EXISTS password_reset_requests (
    request_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    email VARCHAR(160) NOT NULL,
    requested_role ENUM('ADMIN','DOCTOR','PATIENT','NURSE') NOT NULL,
    status ENUM('PENDING','COMPLETED','CLOSED') NOT NULL DEFAULT 'PENDING',
    requested_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_by_user_id BIGINT NULL,
    resolved_at TIMESTAMP NULL,
    CONSTRAINT fk_password_reset_admin FOREIGN KEY (handled_by_user_id) REFERENCES users(user_id),
    INDEX idx_password_reset_status_time (status, requested_at)
);

CREATE TABLE IF NOT EXISTS doctor_password_otps (
    user_id BIGINT PRIMARY KEY,
    otp_hash VARCHAR(100) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    last_sent_at TIMESTAMP NOT NULL,
    attempts TINYINT UNSIGNED NOT NULL DEFAULT 0,
    used_at TIMESTAMP NULL,
    CONSTRAINT fk_doctor_password_otp_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS patient_password_otps (
    user_id BIGINT PRIMARY KEY,
    otp_hash VARCHAR(100) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    last_sent_at TIMESTAMP NOT NULL,
    attempts TINYINT UNSIGNED NOT NULL DEFAULT 0,
    used_at TIMESTAMP NULL,
    CONSTRAINT fk_patient_password_otp_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);
