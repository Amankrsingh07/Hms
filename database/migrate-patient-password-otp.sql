USE smart_hms;
CREATE TABLE IF NOT EXISTS patient_password_otps (
    user_id BIGINT PRIMARY KEY,
    otp_hash VARCHAR(100) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    last_sent_at TIMESTAMP NOT NULL,
    attempts TINYINT UNSIGNED NOT NULL DEFAULT 0,
    used_at TIMESTAMP NULL,
    CONSTRAINT fk_patient_password_otp_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);
