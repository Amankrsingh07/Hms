-- Select the schema used by the running Tomcat configuration before executing.
-- This project's current Eclipse launch configuration uses `SmartHospital`;
-- fresh installs documented in README.md use `smart_hms`.

ALTER TABLE users MODIFY role ENUM('PATIENT','DOCTOR','ADMIN','NURSE','PARAMEDICAL') NOT NULL;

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

ALTER TABLE nursing_staff MODIFY availability_notes ENUM('Present','Unavailable','On Leave') NOT NULL DEFAULT 'Present';

CREATE TABLE IF NOT EXISTS nursing_attendance (
    attendance_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    attendance_date DATE NOT NULL,
    check_in TIME NULL,
    check_out TIME NULL,
    status ENUM('PRESENT','ABSENT','HALF_DAY','LEAVE') NOT NULL DEFAULT 'PRESENT',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_nursing_attendance_user FOREIGN KEY (user_id) REFERENCES users(user_id),
    UNIQUE KEY uq_nursing_attendance_user_date (user_id,attendance_date),
    INDEX idx_nursing_attendance_date_status (attendance_date,status)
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

-- One assigned nurse or paramedical staff member per active admission.
-- The administrator can reassign an admission by updating this unique row.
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
