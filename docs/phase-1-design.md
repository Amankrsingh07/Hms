# Smart Hospital Management System — Phase 1 Design

**Status:** Phase 1 design artifacts. Implementation and runtime verification are subsequent phases.

## 1. Project overview

SHMS is a browser-based, role-aware hospital operations application for patients, doctors, and administrators. Its core modules cover authentication, profiles, departments, appointments, medical records and prescriptions, reports, admissions and beds, and administration. Optional assistance modules provide a rule-based chatbot, preliminary report explanations, and safety-first symptom triage. The system provides preliminary assistance only; it does not diagnose or prescribe.

All persistent operational data and dashboard counts come from MySQL. Server-side authorization protects every patient and staff operation. Uploaded reports are kept outside the public web root. Secrets are supplied through environment configuration and are not committed.

## 2. Proposed compatible stack

| Component | Selected baseline | Laptop check / compatibility |
|---|---|---|
| Java | Java 21 LTS (Temurin 21.0.12.1 installed) | Compile with `--release 21` |
| Servlet/JSP container | Apache Tomcat 10.1.61 | Tomcat 10.1 requires Java 11+; Jakarta Servlet 6.0 / Pages 3.1 use `jakarta.*` packages |
| Web API | Jakarta Servlet 6.0, Jakarta Pages 3.1 | Match Tomcat 10.1; do not mix `javax.servlet` imports |
| Build | Apache Maven 3.10.0 | Not found on PATH; Maven Wrapper can pin the build version |
| IDE | Eclipse IDE for Enterprise Java and Web Developers, 2026-09 R | Not found in checked install locations |
| Database | MySQL Community Server 8.0.46 | Installed; service state could not be queried without Windows service-manager privileges |
| JDBC | MySQL Connector/J 9.x, pinned in `pom.xml` after dependency resolution | Runtime JDBC driver; no credentials in source |
| UI | Bootstrap 5.3.8 (bundled locally), HTML5, CSS3, JavaScript | Bootstrap can be packaged locally; external CDN is optional |
| Password hashing | jBCrypt 0.4 (or maintained BCrypt-compatible library pinned in Maven) | Salted adaptive hash; no plaintext passwords |

The prompt requests Java Servlets/JSP/JDBC, so the design uses those APIs and MVC rather than Spring. Tomcat 10.1 is selected for the current Jakarta APIs; it entails the `jakarta.*` namespace. Pin exact dependency versions in the build and record them in the setup guide after resolving them. Do not silently upgrade framework major versions.

## 3. Functional requirements

- Patients register/sign in, maintain permitted profile data, book appointments, and access only their records, prescriptions, reports, and admission details.
- Doctors see assigned appointments and authorized records, create consultation notes and prescriptions, review reports, and update appointment status.
- Administrators manage departments, staff, appointments, beds, maintenance, admissions, and operational statistics.
- Appointment booking rejects past/invalid slots and conflicting active bookings for the same doctor.
- Bed allocation, discharge, and maintenance changes use transactions and locking; active admissions and bed state remain consistent.
- Report uploads accept configured PDF/JPEG/PNG types and size limits, validate on the server, store files outside the public web root, and enforce authorization at download time.
- The rule-based chatbot handles navigation and hospital workflow questions, and only exposes personal appointment data to the authenticated owner. It does not store conversation history or invent unavailable schedules.
- Report explanation is preliminary, identifies unreadable/incomplete input, uses reference intervals only when present, and never diagnoses or prescribes. OCR and external AI are optional and explicitly configured.
- Triage uses explicit deterministic warning flags (unconsciousness/collapse, severe breathing difficulty, uncontrollable severe bleeding, sudden severe chest pain, stroke warning signs, or severe allergic reaction); any selected flag returns emergency guidance immediately. Without a flag, self-reported severity bands 1–3/4–7/8–10 map to LOW/MODERATE/HIGH. This demo logic is not clinically validated and must not be used as a clinical protocol.

## 4. Non-functional and security requirements

- MVC and layered packages: model, dao, service, controller, filter, util, ai, validation.
- PreparedStatement for SQL, try-with-resources, explicit transaction boundaries, database foreign keys and unique constraints.
- BCrypt password hashing; HTTP-only session cookies, session timeout/rotation, logout invalidation, role checks in filters and services.
- CSRF tokens on state-changing requests, server-side validation, contextual JSP output escaping, generic user errors, server-side structured logs.
- Least-privilege database account; external configuration for DB credentials, file storage path, and optional AI key.
- Synthetic development data only; audit sensitive operations without logging passwords, report contents, or tokens.
- Responsive interface, accessible labels and keyboard navigation, clear validation messages, and no fabricated operational statistics.

## 5. Proposed Maven project structure

```text
smart-hospital-management-system/
├── pom.xml
├── mvnw, mvnw.cmd, .mvn/wrapper/
├── README.md
├── docs/
│   ├── phase-1-design.md
│   ├── setup-eclipse-tomcat.md
│   ├── user-guide.md
│   ├── project-report.md
│   └── diagrams/
├── database/
│   ├── schema.sql
│   └── seed-dev.sql
├── src/main/java/com/shms/
│   ├── model/
│   ├── dao/
│   ├── service/
│   ├── controller/
│   ├── filter/
│   ├── util/
│   ├── ai/
│   └── validation/
├── src/main/resources/
│   └── logback.xml
├── src/main/webapp/
│   ├── assets/{css,js,images}/
│   ├── WEB-INF/{web.xml,views/{auth,patient,doctor,admin,shared}}/
│   └── index.jsp
└── src/test/java/com/shms/
```

Private report files must live in a configured external storage directory, never under `src/main/webapp` or another publicly served directory.

## 6. System architecture

```mermaid
flowchart LR
  B[Patient / Doctor / Admin browser] -->|HTTPS, HTML, Fetch| V[JSP views and static assets]
  V --> C[Servlet controllers]
  C --> F[Authentication, role and CSRF filters]
  F --> S[Service layer and validation]
  S --> D[DAO layer using JDBC PreparedStatements]
  D --> DB[(MySQL 8.0)]
  S --> FS[(Private report storage)]
  S --> AI[AI service interface]
  AI --> RULE[Rule-based local fallback]
  AI -. optional, configured .-> EXT[External AI provider]
  S --> LOG[Audit and application logging]
```

### Request flow

1. The browser submits to a servlet route; filters validate session, role, and CSRF token.
2. The controller parses and validates input, calls a service, and selects a JSP or JSON response.
3. Services own business rules and transaction boundaries; DAOs execute parameterized SQL.
4. The service returns a typed result; views render escaped output. Protected files stream through an authorization-checked controller.

## 7. Database ER diagram (logical design)

```mermaid
erDiagram
  USERS ||--o| PATIENTS : has_profile
  USERS ||--o| DOCTORS : has_profile
  DEPARTMENTS ||--o{ DOCTORS : groups
  PATIENTS ||--o{ APPOINTMENTS : books
  DOCTORS ||--o{ APPOINTMENTS : attends
  PATIENTS ||--o{ MEDICAL_RECORDS : owns
  DOCTORS ||--o{ MEDICAL_RECORDS : authors
  APPOINTMENTS ||--o| MEDICAL_RECORDS : may_generate
  PATIENTS ||--o{ PRESCRIPTIONS : receives
  DOCTORS ||--o{ PRESCRIPTIONS : issues
  APPOINTMENTS ||--o{ PRESCRIPTIONS : may_generate
  PRESCRIPTIONS ||--|{ PRESCRIPTION_ITEMS : contains
  PATIENTS ||--o{ MEDICAL_REPORTS : owns
  USERS ||--o{ MEDICAL_REPORTS : uploads
  BEDS ||--o{ ADMISSIONS : assigned_to
  PATIENTS ||--o{ ADMISSIONS : admitted_as
  ADMISSIONS ||--o| BED_STATUS_HISTORY : records
  BEDS ||--o{ BED_STATUS_HISTORY : changes
  PATIENTS ||--o{ TRIAGE_ASSESSMENTS : requests
  USERS ||--o{ AUDIT_LOGS : performs

  USERS {
    bigint id PK
    varchar email UK
    varchar password_hash
    enum role
    boolean active
    timestamp created_at
  }
  PATIENTS {
    bigint id PK
    bigint user_id FK
    varchar patient_number UK
    date date_of_birth
  }
  DOCTORS {
    bigint id PK
    bigint user_id FK
    bigint department_id FK
    varchar license_number UK
    varchar specialization
  }
  DEPARTMENTS {
    bigint id PK
    varchar name UK
    boolean active
  }
  APPOINTMENTS {
    bigint id PK
    bigint patient_id FK
    bigint doctor_id FK
    datetime starts_at
    enum status
  }
  MEDICAL_RECORDS {
    bigint id PK
    bigint patient_id FK
    bigint doctor_id FK
    bigint appointment_id FK
    text diagnosis
    text notes
    timestamp created_at
  }
  PRESCRIPTIONS {
    bigint id PK
    bigint patient_id FK
    bigint doctor_id FK
    bigint appointment_id FK
    timestamp created_at
  }
  PRESCRIPTION_ITEMS {
    bigint id PK
    bigint prescription_id FK
    varchar medicine_name
    varchar instructions
  }
  MEDICAL_REPORTS {
    bigint id PK
    bigint patient_id FK
    bigint uploaded_by_user_id FK
    varchar storage_key UK
    varchar media_type
    bigint size_bytes
  }
  BEDS {
    bigint id PK
    varchar bed_number UK
    varchar ward
    enum status
  }
  ADMISSIONS {
    bigint id PK
    bigint patient_id FK
    bigint bed_id FK
    datetime admitted_at
    datetime discharged_at
  }
  BED_STATUS_HISTORY {
    bigint id PK
    bigint bed_id FK
    bigint admission_id FK
    enum old_status
    enum new_status
    timestamp changed_at
  }
  TRIAGE_ASSESSMENTS {
    bigint id PK
    bigint patient_id FK
    enum urgency
    text symptom_summary
    timestamp created_at
  }
  AUDIT_LOGS {
    bigint id PK
    bigint actor_user_id FK
    varchar action
    varchar entity_type
    bigint entity_id
    timestamp created_at
  }
```

Implementation constraints: make email and identifiers unique; index appointment `(doctor_id, starts_at, status)`, patient/date lookups, bed ward/status filters, and report ownership. MySQL has no partial unique index for one active admission per bed, so enforce it transactionally by locking the bed and checking active admissions before insert. Add `CHECK` constraints where supported and retain service-layer validation. The final SQL will define exact lengths, nullability, indexes, delete/update policies, and seed only synthetic users.

## 8. Application modules and navigation

| Role | Main navigation |
|---|---|
| Public | Home, departments, doctor directory, sign in, patient registration |
| Patient | Dashboard, profile, appointments, medical history, prescriptions, reports, chatbot, symptom triage, admission/bed details |
| Doctor | Dashboard, assigned appointments, patient records, consultation, prescriptions, report review |
| Administrator | Dashboard, patients, doctors, departments, appointments, beds, admissions, maintenance, audit activity |

Modules: identity and access; patient profile; doctor/staff; departments; appointments; medical records; prescriptions; report upload/access/explanation; bed inventory; admission/discharge; rule-based chatbot; rule-based triage; dashboard/reporting; audit/configuration.

## 9. Development roadmap

1. Requirements, architecture, and relational design (this document).
2. Maven WAR project, configuration conventions, Tomcat/Eclipse import guide.
3. JDBC configuration, logging, shared exceptions, validation, MVC foundation.
4. Registration/login, BCrypt, sessions, CSRF and role filters.
5. Patient/doctor/department/appointment flows and booking-conflict prevention.
6. Medical records, prescriptions, secure report storage and downloads.
7. Bed inventory, admissions, allocation/discharge transactions and audit history.
8. Rule-based chatbot, deterministic triage, PDF text extraction; optional external AI/OCR remains opt-in.
9. Integration and verification against a running MySQL/Tomcat installation, security and role checks, failure scenarios.
10. Deployment guide, project report, DFD, final diagrams, user guide, viva material.

Each phase must identify files, schema changes, setup steps, verification cases and limitations. No completion claim is made for a phase until its artifacts and integration are checked.

## 10. Setup notes and current limitations

- Installed and version-checked: Temurin JDK 21.0.12.1 and MySQL client/server 8.0.46.
- Not found in PATH or checked install locations: Maven, Tomcat, Eclipse Enterprise Java package.
- Windows denied service enumeration without Service Control Manager privileges; MySQL server running state remains unverified.
- Do not store real patient data in the development seed. Configure a dedicated local DB account and a private report storage directory before running.
- This design document is Phase 1; it is not a deployable application. Build and live database/runtime verification have not yet occurred.


