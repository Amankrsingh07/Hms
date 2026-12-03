# Smart HMS — local setup and run

## Current local run
Eclipse Tomcat 10.1.61 is configured and running at:

- Login: `http://localhost:8080/smart-hms/admin/login`
- Admin: `admin@shms.local`
- Doctor: `doctor@shms.local`
- Patient: `patient@shms.local`
- Development password for the three seeded accounts: `Password@123`

These are local demo credentials only. Change/remove them before any shared deployment. The existing `smart_hms` database was kept intact during this run; no seed script or password reset was applied.

## Project components
- Source: `C:\Users\sachi\OneDrive\Desktop\Hospital`
- Stack: Java 21, Jakarta Servlet 6/JSP, Tomcat 10.1, MySQL 8
- Database: existing MySQL Workbench connection `Smart HMS`, schema `smart_hms`
- Private uploaded reports: the configured output-folder `private-reports` directory, outside the deployed web root

## Run using Eclipse
1. Start MySQL Server and ensure the existing `Smart HMS` connection is available.
2. In Eclipse, use the `Tomcat v10.1 Server at localhost` server, with project context `/smart-hms`.
3. Keep `SHMS_DB_URL`, `SHMS_DB_USER`, and `SHMS_DB_PASSWORD` configured in the server launch environment. Do not commit or share the password. For a safer shared setup, use a least-privilege MySQL account instead of the local `root` account.
4. Open the login URL above and sign in with a development account.

## Build a fresh WAR
From the project root, use JDK 21 and run `mvnw.cmd clean test package`. On this computer, the wrapper currently fails before Maven starts with a PowerShell null-array error; install/configure Maven or repair the wrapper environment before expecting this command to work. The delivered WAR contains the active auth/database fixes and existing application dependencies, but it is not from a fresh clean Maven build in this session.

## Database safety
`database/schema.sql` creates missing tables but does not replace existing rows. Compare the live schema before applying any SQL migration. `database/seed-dev.sql` is intended only for a disposable development schema; it upserts the demo accounts and should not be used on production or personal data.

## Scope of live verification
All three demo-role logins, dashboard/portal GETs, and logout submissions returned the expected role portal/login page in the local Tomcat run. A patient-to-admin access check returned HTTP 403. Appointment creation, report upload, triage consent, bed allocation/discharge, and other write workflows were not exercised during this final verification.

