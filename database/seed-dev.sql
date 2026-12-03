USE smart_hms;

INSERT INTO departments (name, description) VALUES
('General Medicine', 'General consultation and primary care'),
('Cardiology', 'Heart and vascular care'),
('Emergency', 'Emergency and urgent care')
ON DUPLICATE KEY UPDATE description = VALUES(description);

-- Password for all demo users: Password@123
INSERT INTO users (full_name, email, password_hash, role, phone) VALUES
('System Administrator', 'admin@shms.local', '$2a$10$m.EdlAAW/j2JRqZ4ORQa4eIHah1S.SoJtuuOtXtBXjNUNkw4qitpq', 'ADMIN', '9000000000'),
('Dr. Asha Mehta', 'doctor@shms.local', '$2a$10$m.EdlAAW/j2JRqZ4ORQa4eIHah1S.SoJtuuOtXtBXjNUNkw4qitpq', 'DOCTOR', '9000000001'),
('Rohan Sharma', 'patient@shms.local', '$2a$10$m.EdlAAW/j2JRqZ4ORQa4eIHah1S.SoJtuuOtXtBXjNUNkw4qitpq', 'PATIENT', '9000000002')
ON DUPLICATE KEY UPDATE full_name = VALUES(full_name), password_hash = VALUES(password_hash);

-- Local-only Nurse demo account. Password: Password@123. Self-registered accounts still require Admin approval.
INSERT INTO users (full_name, email, password_hash, role, phone)
SELECT 'Demo Nurse', 'nurse@shms.local', '$2a$10$m.EdlAAW/j2JRqZ4ORQa4eIHah1S.SoJtuuOtXtBXjNUNkw4qitpq', 'NURSE', '9000000003'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE email = 'nurse@shms.local');

INSERT INTO doctors (user_id, department_id, specialization, qualification)
SELECT u.user_id, d.department_id, 'Internal Medicine', 'MBBS, MD'
FROM users u
JOIN departments d ON d.name = 'General Medicine'
WHERE u.email = 'doctor@shms.local'
ON DUPLICATE KEY UPDATE specialization = VALUES(specialization);

INSERT INTO nursing_staff (user_id, staff_type, designation, department_id, shift_name)
SELECT u.user_id, 'NURSE', 'Registered Nurse', d.department_id, 'Day'
FROM users u JOIN departments d ON d.name = 'General Medicine'
WHERE u.email = 'nurse@shms.local' AND u.role = 'NURSE' AND u.status = 'ACTIVE'
ON DUPLICATE KEY UPDATE staff_type = VALUES(staff_type), designation = VALUES(designation), department_id = VALUES(department_id), shift_name = VALUES(shift_name);

INSERT INTO patients (user_id, date_of_birth, gender, blood_group, address, emergency_contact)
SELECT user_id, '2002-05-15', 'MALE', 'B+', 'Demo address', 'Parent - 9111111111'
FROM users
WHERE email = 'patient@shms.local'
ON DUPLICATE KEY UPDATE address = VALUES(address);

INSERT INTO beds (bed_number, ward, department_id, bed_type, status)
SELECT 'GM-101', 'Ward A', department_id, 'General', 'FREE' FROM departments WHERE name = 'General Medicine'
UNION ALL
SELECT 'GM-102', 'Ward A', department_id, 'General', 'FREE' FROM departments WHERE name = 'General Medicine'
UNION ALL
SELECT 'ER-201', 'Emergency Ward', department_id, 'Emergency', 'MAINTENANCE' FROM departments WHERE name = 'Emergency'
ON DUPLICATE KEY UPDATE bed_number = VALUES(bed_number);

INSERT INTO appointments (patient_id, doctor_id, appointment_time, reason, status)
SELECT p.patient_id, d.doctor_id, TIMESTAMP(DATE_ADD(CURRENT_DATE, INTERVAL 1 DAY), '10:00:00'), 'Routine fever consultation', 'CONFIRMED'
FROM patients p
JOIN users pu ON pu.user_id = p.user_id AND pu.email = 'patient@shms.local'
JOIN doctors d
JOIN users du ON du.user_id = d.user_id AND du.email = 'doctor@shms.local'
WHERE NOT EXISTS (
    SELECT 1 FROM appointments existing
    WHERE existing.patient_id = p.patient_id AND existing.doctor_id = d.doctor_id AND existing.reason = 'Routine fever consultation'
);

INSERT INTO medical_records (patient_id, doctor_id, diagnosis, treatment_notes)
SELECT p.patient_id, d.doctor_id, 'Seasonal fever', 'Hydration, rest, and follow-up if fever continues.'
FROM patients p
JOIN users pu ON pu.user_id = p.user_id AND pu.email = 'patient@shms.local'
JOIN doctors d
JOIN users du ON du.user_id = d.user_id AND du.email = 'doctor@shms.local'
WHERE NOT EXISTS (
    SELECT 1 FROM medical_records mr
    WHERE mr.patient_id = p.patient_id AND mr.doctor_id = d.doctor_id AND mr.diagnosis = 'Seasonal fever'
);

INSERT INTO prescriptions (record_id, notes)
SELECT mr.record_id, 'Paracetamol 500mg if fever is high, as advised by doctor. Drink fluids.'
FROM medical_records mr
WHERE mr.diagnosis = 'Seasonal fever'
AND NOT EXISTS (
    SELECT 1 FROM prescriptions pr WHERE pr.record_id = mr.record_id
);
