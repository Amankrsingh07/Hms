-- Run once only when the existing appointments table does not have request_key.
-- This protects appointment booking from duplicate submissions after a retry.
ALTER TABLE appointments ADD COLUMN request_key CHAR(36) NULL;
CREATE UNIQUE INDEX uq_appointments_request_key ON appointments(request_key);
