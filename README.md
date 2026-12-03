# Smart Hospital Management System

Java 21 / Jakarta Servlet 6 / JSP application packaged as a Maven WAR for Tomcat 10.1 and MySQL 8. The active implementation is under `complete-system/main`; the original starter under `src/` is retained as a backup/reference and is not part of the WAR build.

## Implemented modules

- Login, patient registration, BCrypt password storage, role checks, session ID rotation, CSRF tokens, and POST logout.
- Patient profile, doctor directory, appointment booking/cancellation/rescheduling with slot validation and ownership checks.
- Doctor appointment queue and patient medical records/prescriptions, restricted to assigned patients.
- Admin department, doctor, patient, appointment, bed, admission, and discharge management.
- Nurse and paramedical registration with admin approval, role-specific portal access, attendance, and admin assignment of active admissions.
- Private report upload (PDF/JPG/PNG magic-byte checks and 10 MB limit), preliminary report analysis, and role/ownership-gated download.
- Symptom triage with emergency warning guidance and opt-in storage; patient-scoped local chatbot.
- Rule-based symptom-to-specialty recommendations with emergency-first guidance, active doctor matching, and booking through the existing appointment and slot-validation workflow.
- Admin AI Manager for consented assessment history, filters, review statuses, and an audit trail. No external AI provider is configured; recommendations are labeled as estimates.

See `docs/SHMS_Project_Report.md` for the architecture and ER diagrams, module descriptions, testing checklist, limitations, and viva questions. See `docs/smart-hms-setup-guide.md` for local setup.
For Nurse/Paramedical registration, approval, assignment, attendance, and report setup, see `database/nursing-portal-setup.md`.

Triage and report analysis provide preliminary informational support and do not diagnose. Use synthetic records during development.

## Requirements

- JDK 21 or later (this machine has JDK 26)
- MySQL Server 8
- Apache Tomcat 10.1 (Jakarta Servlet 6)
- Maven 3.10 (or the included `mvnw.cmd`)

## Database setup

The matching schema is `database/schema.sql` and creates `smart_hms`. For an existing `smart_hms` database, first compare its tables/columns with that schema. Run `database/migrate-smart-hms-appointment-slots.sql` to replace the old unique doctor/time index with an index that permits reusing cancelled slots. The migration preserves all rows. Do not run the optional seed script on production data.

For an existing database without the `appointments.request_key` column, run `database/migrate-appointment-request-key.sql` once to enable safe appointment form retries.

For an existing database, also run `database/migrate-ai-manager-triage.sql` once before deploying this feature. It adds recommendation and review metadata to existing symptom assessments without deleting records.

`database/seed-dev.sql` creates synthetic demo users and records, including `nurse@shms.local` for the Nurse Portal. Demo password for all seeded users: `Password@123`. Run only on a disposable development database.

## Local configuration

Set these variables in the Tomcat server process or Eclipse launch configuration. Create the database and a least-privilege MySQL login separately; never put a real password in source control.

```powershell
$env:SHMS_DB_URL='jdbc:mysql://localhost:3306/smart_hms?serverTimezone=UTC'
$env:SHMS_DB_USER='shms_app'
$env:SHMS_DB_PASSWORD='your-local-database-password'
$env:SHMS_REPORT_DIR='C:\shms-private-reports'
```

`SHMS_REPORT_DIR` must be writable by Tomcat and outside the deployed web root. If omitted, uploads go to a private folder under the Tomcat process user's home directory.

For an existing database, run `database/migrate-attendance-checkin-location.sql` after the nursing portal migration. Then sign in as Admin, open **Nursing & attendance → Hospital check-in area**, and set the location from a device physically at the hospital. Choose the allowed radius (25–5000 meters; demo default is 100 m). Doctors, nurses, and paramedical staff are blocked from checking in or out outside that radius. Browser location requires HTTPS, except for localhost development.

## Run from Eclipse

1. Choose **File → Import → Maven → Existing Maven Projects** and select this `Hospital` folder. The local Eclipse project name is `smart-hospital-management-system-local` so it can coexist with any old workspace entry.
2. In **Window → Preferences → Java → Installed JREs**, select the installed JDK 26. Keep compiler compliance/release at Java 21; the project JRE container is set to JavaSE-26.
3. Run **Maven → Update Project**, then **Run As → Maven build…** with goal `package -DskipTests`. This creates `target/classes` and `target/wtp-libs`, which Eclipse deploys to `WEB-INF/classes` and `WEB-INF/lib` respectively.
4. Add the project to an Eclipse **Tomcat 10.1** server. In the server launch configuration, set `SHMS_DB_URL`, `SHMS_DB_USER`, `SHMS_DB_PASSWORD`, and `SHMS_REPORT_DIR` for that Tomcat process. Use your local MySQL account values; the schema must already be created.
5. Choose **Clean** and **Publish** on the Tomcat server. Confirm the deployed app has `WEB-INF/classes/com/shms/controller/LoginServlet.class` and `WEB-INF/lib/mysql-connector-j-9.5.0.jar` directly in their expected folders. Open `http://localhost:8080/smart-hms/`.

The checked-in Eclipse deployment metadata maps compiled classes and `target/wtp-libs` directly to `WEB-INF/classes` and `WEB-INF/lib`; avoid adding the Maven classpath container as a second deployment entry, since that can place JARs in a nested path Tomcat does not load. Servlet and filter routes are declared in `complete-system/main/webapp/WEB-INF/web.xml` so startup does not depend on annotation scanning.

### Password recovery OTP delivery

Password recovery is available by OTP for **Patient** and **Doctor** accounts. Configure the delivery provider in the **Tomcat server launch configuration** in Eclipse (**Run → Run Configurations… → Apache Tomcat → Environment**), then restart Tomcat. Do not put provider credentials in source files or commit them.

For SMS delivery, set `SHMS_TWILIO_ACCOUNT_SID`, `SHMS_TWILIO_API_KEY_SID`, and `SHMS_TWILIO_API_KEY_SECRET`, plus either `SHMS_TWILIO_MESSAGING_SERVICE_SID` or `SHMS_TWILIO_FROM`. Password recovery uses only the user's registered mobile number.

Password recovery sends OTP by SMS to the registered mobile number for active Patient and Doctor accounts. Admin and Nurse account recovery is not available through OTP. The recovery page displays a generic confirmation even when no active account matches or SMS delivery fails.

### Patient email notifications

For Gmail, enable 2-Step Verification, create a Google App Password, then configure `SHMS_SMTP_AUTH=app-password`, host `smtp.gmail.com`, port `587`, your Gmail address for both `SHMS_SMTP_FROM` and `SHMS_SMTP_USER`, and the App Password as `SHMS_SMTP_PASSWORD`. Keep `.env` private. For Outlook.com, register a public client app that supports personal Microsoft accounts, grant delegated `SMTP.Send`, and enable public client flows. Then authorize the sender once with `./authorize-outlook.ps1 -ClientId <application-client-id>` and complete the Microsoft device sign-in. It writes OAuth settings to the ignored `.env` file and stores the refresh token under ignored `target/hospital-oauth`. Restart Tomcat after configuration. With SMTP configured, the app emails patients after successful sign-in, registration, booking, patient cancellation requests, reschedules, doctor/admin cancellations, doctor absence, and saved or updated medical records/prescriptions. Medical report emails include a PDF with the saved assessment, care notes, and prescription details. Registration PDFs contain only name/email/phone; passwords are never included.  A background task sends one reminder around 24 hours before an active appointment; its sent-ID guard is in memory, so restarting Tomcat can cause a reminder to be resent if restart occurs in the reminder window.

## Build and deploy

From this folder:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-26.0.2.1'
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
.\mvnw.cmd clean test package
```

Deploy `target/smart-hms.war` to Tomcat 10.1; its default context path is `/smart-hms`. Set the database/report environment variables for the Tomcat process before starting it. The WAR is not ready to run until a matching schema, DB credentials, and Tomcat environment are configured.



