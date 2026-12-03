-- Safe, additive migration. Existing clinical records remain active and unchanged.
ALTER TABLE medical_records
    ADD COLUMN deleted_at TIMESTAMP NULL,
    ADD COLUMN deleted_by_user_id BIGINT NULL,
    ADD CONSTRAINT fk_records_deleted_by FOREIGN KEY (deleted_by_user_id) REFERENCES users(user_id);

ALTER TABLE prescriptions
    ADD COLUMN deleted_at TIMESTAMP NULL,
    ADD COLUMN deleted_by_user_id BIGINT NULL,
    ADD CONSTRAINT fk_prescriptions_deleted_by FOREIGN KEY (deleted_by_user_id) REFERENCES users(user_id);

CREATE INDEX idx_medical_records_deleted_at ON medical_records(deleted_at);
CREATE INDEX idx_prescriptions_deleted_at ON prescriptions(deleted_at);
