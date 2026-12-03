# Smart Hospital Management System — Project Report

## Abstract

Smart Hospital Management System (SHMS) is a Java web application for patient, doctor, and hospital administrator workflows. It combines account and profile management, appointments, clinical notes and prescriptions, protected report storage, rule-based patient assistance, preliminary symptom triage, and transactional bed allocation. The application uses server-rendered JSP pages and Java Servlets with JDBC and MySQL. Its local chatbot and report extraction work without a remote AI credential. Medical output is preliminary and requires clinician review.

## Introduction and problem statement

Hospitals coordinate patient registration, clinician schedules, visits, records, and bed occupancy across different operational processes. A disconnected workflow can make it hard to find current information and can create duplicate appointments or inconsistent bed status. SHMS provides one role-based web portal backed by a relational database. It is an academic implementation and is not clinically validated or approved for live patient care.

## Objectives and scope

- Provide separate patient, doctor, and administrator portals.
- Store application data in MySQL and use parameterized JDBC operations.
- Protect sessions, forms, role-specific actions, and uploaded reports.
- Prevent duplicate active appointment slots and duplicate active patient admissions.
- Support rule-based FAQ guidance and explicit emergency warning triage.
- Show current bed counts and refresh administrator bed status asynchronously.

This is a web application only. It does not provide mobile apps, OCR, clinically validated AI diagnosis, live calendar integrations, payment workflows, or production-grade hospital identity integration.

## Technology and compatibility

| Component | Version / choice |
|---|---|
| Java | JDK 21 |
| Web layer | Jakarta Servlet 6.0, JSP/Jakarta Pages 3.1 |
| Application server | Apache Tomcat 10.1 |
| Database | MySQL 8, Connector/J 9.5 |
| Build | Maven WAR, Maven compiler release 21 |
| UI | JSP, HTML5, CSS3, JavaScript, local Bootstrap 5.3.8 CSS |
| Passwords | BCrypt 0.4 |
| PDF text extraction | Apache PDFBox 3.0.5 |

## Architecture

```mermaid
flowchart LR
  Browser[Patient / Doctor / Admin browser] --> JSP[JSP views and local CSS/JS]
  JSP --> Servlet[Servlet controllers]
  Servlet --> Filter[Authentication, role and CSRF filters]
  Servlet --> Service[Services: auth, triage, report, chatbot]
  Servlet --> DAO[JDBC DAO]
  Service --> DAO
  DAO --> DB[(MySQL smart_hms)]
  Servlet --> Storage[(Private report directory)]
```

The MVC and DAO layers are under `complete-system/main/java/com/shms`; JSP views are under `complete-system/main/webapp/WEB-INF/views`. The former starter under `src/` remains as a reference and is not included in the WAR.

## Database relationship diagram

```mermaid
erDiagram
  USERS ||--o| PATIENTS : profile
  USERS ||--o| DOCTORS : profile
  DEPARTMENTS ||--o{ DOCTORS : assigns
  PATIENTS ||--o{ APPOINTMENTS : books
  DOCTORS ||--o{ APPOINTMENTS : receives
  PATIENTS ||--o{ MEDICAL_RECORDS : owns
  DOCTORS ||--o{ MEDICAL_RECORDS : writes
  APPOINTMENTS o|--o{ MEDICAL_RECORDS : may_reference
  MEDICAL_RECORDS ||--o{ PRESCRIPTIONS : produces
  PRESCRIPTIONS ||--o{ PRESCRIPTION_ITEMS : contains
  PATIENTS ||--o{ MEDICAL_REPORTS : uploads
  USERS ||--o{ MEDICAL_REPORTS : uploader
  PATIENTS ||--o{ ADMISSIONS : admitted
  BEDS ||--o{ ADMISSIONS : assigned
  USERS ||--o{ ADMISSIONS : admits
  BEDS ||--o{ BED_STATUS_HISTORY : history
  USERS o|--o{ BED_STATUS_HISTORY : changes
  PATIENTS ||--o{ TRIAGE_ASSESSMENTS : assesses
  USERS ||--o{ CHATBOT_CONVERSATIONS : chats
  USERS o|--o{ AUDIT_LOGS : acts
```

The complete DDL and foreign keys are in `database/schema.sql`. Appointment slot index changes for an existing database are in `database/migrate-smart-hms-appointment-slots.sql`.

## Modules and navigation

- **Patient:** register/login, edit permitted profile fields, browse active doctors, book/cancel/reschedule appointments, view history, prescriptions, reports, active admission, ask the local chatbot, and run preliminary triage.
- **Doctor:** view assigned appointments and patients, update appointment status, create a medical record and prescription note for an assigned patient, and review/download reports for assigned patients.
- **Administrator:** dashboard statistics from MySQL, manage departments and staff accounts, review appointments, create beds, allocate/discharge patients, manage maintenance status, and view current admission/bed state.
- **Report assistance:** validate PDF/JPG/PNG signature and size, store outside web root, extract selectable PDF text, and gate download by owner/assigned doctor/admin.
- **Bed operations:** status transitions and admissions use transactions and row locks; the bed list refreshes with an admin-only JSON request every 30 seconds.

## Security and data handling

Passwords use BCrypt. SQL inputs use prepared statements. Role checks run server-side. State-changing forms use session-bound CSRF tokens; logout is POST-only. Login rotates the session identifier and CSRF token. JSP output is escaped. Database secrets are read only from `SHMS_DB_URL`, `SHMS_DB_USER`, and `SHMS_DB_PASSWORD`. Reports use random stored names under `SHMS_REPORT_DIR` (outside the deployed web root); downloads verify database authorization and stored-name format. Use synthetic data only.

## AI and report-analysis limitations

The chatbot is a local rule-based fallback. It reads only the logged-in patient's appointment records for appointment questions and lists active doctors without claiming that their schedules are live. It does not use an external model or require an API key. PDFBox extracts selectable PDF text for a short preview; scanned PDFs and images are stored safely but OCR is not configured. No laboratory ranges are interpreted, and no diagnosis or prescription is generated. The triage engine is a simple documented keyword/severity ruleset, not a validated clinical protocol. Emergency warnings instruct users to seek immediate care; a LOW result does not guarantee safety.

## Testing and validation

Existing Surefire output records five JUnit tests for triage and input validation; those tests were not rerun during the final live fix. The bundled Maven wrapper currently exits before Maven starts with a PowerShell null-array error. In the local Eclipse Tomcat run on 22 October 2026, admin, doctor, and patient demo logins succeeded and each role dashboard/portal returned HTTP 200. The following write-path integration checks remain to be run:

1. Register/login; reject wrong password; verify session logout and role denial.
2. Book two appointments for the same doctor/time; verify the second is rejected; cancel then rebook the slot.
3. Verify a doctor cannot alter another doctor's appointment or create records for an unassigned patient.
4. Allocate one bed concurrently to two patients; verify one active admission only; reject occupied/maintenance beds; discharge and verify bed/history.
5. Upload valid/invalid signature files and oversized reports; verify owner, assigned doctor, and unauthorized download behavior.
6. Verify triage consent controls persistence and emergency rules outrank low severity.
7. Verify admin bed AJAX refresh and department/account creation against actual DB rows.

## Setup and deployment

1. Review `database/schema.sql`. If using the existing `smart_hms` database, inspect its column definitions and run the data-preserving appointment index migration if required. Do not import seed data into real or valued records.
2. Optionally run `database/seed-dev.sql` only in a disposable development database. All seeded demo users use `Password@123`; change/remove them before any shared deployment.
3. Create a least-privilege MySQL account and set the four environment variables documented in `README.md` in the Tomcat process or Eclipse server launch configuration.
4. Set `SHMS_REPORT_DIR` to a Tomcat-writable directory outside the web root.
5. Import this folder as an existing Maven project in Eclipse Enterprise Java. Select JDK 21 and a Tomcat 10.1 runtime.
6. Run `mvnw.cmd clean test package` and deploy `target/smart-hms.war` to Tomcat (default context path: `/smart-hms`).
7. Confirm the database connection and execute the integration checklist before demonstration.

Live run note (22 October 2026): Tomcat 10.1.61 serves the app at `http://localhost:8080/smart-hms`, connected to the existing `smart_hms` schema. Role-specific login was fixed in `AuthFilter`; `DatabaseUtil` now explicitly loads the MySQL JDBC driver; Eclipse's active WTP deployment received the required runtime libraries. Admin, doctor, and patient sign-ins each reached the expected portal, all six dashboard/portal GET checks returned HTTP 200, and logout from each role returned to the login page using a valid CSRF token. A patient request to the admin dashboard returned HTTP 403. Existing database rows were preserved. This verifies the authentication and portal smoke path, not every appointment, report, triage, prescription, or bed write operation. The Maven wrapper still fails before compilation, so the delivered WAR is not the output of a fresh clean Maven build.

## Functional test cases

| Area | Positive case | Negative case |
|---|---|---|
| Authentication | Correct credentials enter role portal | Wrong credentials do not create a session |
| Appointment | Free slot is booked | Same doctor/time conflict rejected |
| Medical record | Assigned doctor saves notes | Unassigned doctor write rejected |
| Report | Valid PDF stored and owner downloads | Invalid signature and unauthorized download rejected |
| Triage | Consent persists assessment | No consent stores no assessment |
| Bed | Free bed allocation/discharge updates status | Occupied/maintenance/duplicate active allocation rejected |
| CSRF | Valid form token accepted | Missing/invalid token rejected |

## Limitations and future scope

A live, clinical deployment requires schema verification, least-privilege credentials, Tomcat configuration, clinician review of triage and report language, access auditing, stronger operational monitoring, backup/retention rules, and integration tests. Further academic development can add OCR, clinically reviewed reference-range parsing, prescription item editing, department reassignment workflows, pagination/search, audit dashboards, and a hospital-approved AI provider behind a privacy-reviewed service interface.

## Conclusion

SHMS packages hospital administration and patient-support workflows in the requested Java/JSP/Servlet/JDBC/MySQL stack. It is live locally for all three demo-role sign-ins and their portals. The appointment, report, triage, prescription, and bed write workflows still need integration testing. The project is an academic implementation, not a clinically validated or production-ready hospital system.

## Viva questions and short answers

1. **Why use MVC?** It separates request handling, data access/business logic, and views, which simplifies testing and maintenance.
2. **Why PreparedStatement?** It binds data separately from SQL syntax and reduces SQL injection risk.
3. **Why BCrypt?** Passwords are stored as slow salted hashes rather than recoverable plaintext.
4. **How is a booking conflict prevented?** The DAO locks the doctor row, checks active bookings in a transaction, then inserts the request.
5. **Why is a report outside webroot?** A direct URL cannot bypass the servlet's ownership and role authorization.
6. **What does triage mean here?** A preliminary keyword/severity routing hint, not diagnosis or a clinically validated protocol.
7. **What is the chatbot AI integration?** The current implementation is an offline rule-based service with authenticated appointment context; no remote model is configured.
8. **How is bed consistency maintained?** Allocation/discharge transactions lock bed/admission rows and update status with history.
9. **Why does an existing DB need migration?** A unique doctor/time index prevents reuse of a cancelled slot; the replacement index preserves rows while allowing the application to enforce active-slot conflict rules.
10. **What remains before live demo?** Run the remaining database-backed integration checklist and review the local demo credentials before sharing the deployment.



