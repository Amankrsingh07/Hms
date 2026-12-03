USE SmartHospital;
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
