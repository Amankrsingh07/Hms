-- Run once against an existing smart_hms database before deploying the AI Manager update.
-- This preserves existing triage assessments and adds only review metadata.
ALTER TABLE triage_assessments
    ADD COLUMN recommended_specialties VARCHAR(500) NULL AFTER consent_to_store,
    ADD COLUMN manager_status ENUM('PENDING','REVIEWED','APPOINTMENT_BOOKED','CLOSED') NOT NULL DEFAULT 'PENDING' AFTER recommended_specialties;

CREATE INDEX idx_triage_manager_status_created ON triage_assessments(manager_status, created_at);

CREATE TABLE ai_manager_config (
    config_key VARCHAR(80) PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);
INSERT INTO ai_manager_config(config_key,enabled) VALUES('symptom_recommendations',TRUE);

CREATE TABLE symptom_specialty_mappings (
    mapping_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    symptom_keyword VARCHAR(100) NOT NULL,
    specialty VARCHAR(120) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_symptom_specialty_keyword (symptom_keyword,specialty)
);
INSERT INTO symptom_specialty_mappings(symptom_keyword,specialty) VALUES
('rash','Dermatology'),('itching','Dermatology'),('skin','Dermatology'),
('tooth pain','Dentistry'),('gum','Dentistry'),
('eye discomfort','Ophthalmology'),('vision','Ophthalmology'),
('joint pain','Orthopedics'),('knee','Orthopedics'),('back pain','Orthopedics'),
('stomach','Gastroenterology'),('digestive','Gastroenterology'),('abdominal','Gastroenterology'),
('fever','General Medicine'),('cough','General Medicine'),('headache','General Medicine');
