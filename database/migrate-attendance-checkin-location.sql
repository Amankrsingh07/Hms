-- Select the schema used by the running Tomcat configuration before executing.
-- Adds GPS coordinates and reported accuracy for attendance check-ins and check-outs.
ALTER TABLE nursing_attendance
    ADD COLUMN check_in_latitude DECIMAL(10,7) NULL,
    ADD COLUMN check_in_longitude DECIMAL(10,7) NULL,
    ADD COLUMN check_in_accuracy_m DECIMAL(10,2) NULL,
    ADD COLUMN check_out_latitude DECIMAL(10,7) NULL,
    ADD COLUMN check_out_longitude DECIMAL(10,7) NULL,
    ADD COLUMN check_out_accuracy_m DECIMAL(10,2) NULL;

CREATE TABLE IF NOT EXISTS app_settings (
    setting_key VARCHAR(120) PRIMARY KEY,
    setting_value VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);
