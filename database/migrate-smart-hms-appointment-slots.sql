-- Safe, data-preserving migration for an existing smart_hms schema.
-- Run once in MySQL Workbench. It only adjusts appointment indexes.
USE smart_hms;

SET @drop_old_unique = (
  SELECT IF(COUNT(*) > 0,
    'ALTER TABLE appointments DROP INDEX uq_doctor_slot',
    'SELECT "uq_doctor_slot already absent"')
  FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'appointments'
    AND index_name = 'uq_doctor_slot'
);
PREPARE drop_old_unique_stmt FROM @drop_old_unique;
EXECUTE drop_old_unique_stmt;
DEALLOCATE PREPARE drop_old_unique_stmt;

SET @add_slot_index = (
  SELECT IF(COUNT(*) = 0,
    'CREATE INDEX idx_appointments_doctor_time_status ON appointments (doctor_id, appointment_time, status)',
    'SELECT "appointment slot index already present"')
  FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'appointments'
    AND index_name = 'idx_appointments_doctor_time_status'
);
PREPARE add_slot_index_stmt FROM @add_slot_index;
EXECUTE add_slot_index_stmt;
DEALLOCATE PREPARE add_slot_index_stmt;

-- Add the queue state used for requests made while a doctor's slot is occupied.
ALTER TABLE appointments
    MODIFY status ENUM('PENDING','CONFIRMED','COMPLETED','CANCELLED','WAITLISTED') NOT NULL DEFAULT 'PENDING';
