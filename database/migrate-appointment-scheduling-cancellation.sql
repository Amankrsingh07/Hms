-- Run against the active Smart HMS database after taking a backup.
-- Existing appointments and doctor records are preserved; existing doctors receive 09:00-17:00 hours.
ALTER TABLE doctors
    ADD COLUMN work_start TIME NOT NULL DEFAULT '09:00:00',
    ADD COLUMN work_end TIME NOT NULL DEFAULT '17:00:00';

CREATE TABLE appointment_cancellation_requests (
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
