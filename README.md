# Digital Hostel Food Management System

MCA project for advance meal selection, collection verification and food waste tracking.
Phase 1 provides the Spring Boot foundation and MySQL schema. No user accounts, role
dashboards or meal workflows are available yet. Spring Security protects all routes.

## Run on the configured Windows machine

Start the MySQL 8.0 server on 127.0.0.1:3306. In PowerShell:

```powershell
cd 'D:\final year project mca\digital-hostel-food-management'
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -Command '. .\local-env.ps1; .\mvnw.cmd verify'
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -Command '. .\local-env.ps1; .\mvnw.cmd spring-boot:run'
```

The policy applies to that PowerShell process only. The helper selects the local
Microsoft JDK 21 and loads Windows user-encrypted database credentials from
`%LOCALAPPDATA%\HostelFood\hostel_app.xml` and `hostel_test.xml`. They are bound
to the current Windows account and computer. Do not copy them into Git.

Look for `Started HostelFoodApplication`. In another terminal run:

```powershell
curl.exe -i -H "Accept: application/json" http://localhost:8080/
```

An unauthenticated HTTP 401 is expected. Stop with Ctrl+C.

## Fresh installation

1. Install JDK 21 and set `JAVA_HOME`. Use the included Maven 3.9.16 wrapper.
   Install MySQL 8.0.16+ with TLS and enforced check constraints (tested on 8.0.46).
2. In Workbench connect as a schema owner. Confirm the target names are unused
   or already contain this schema. Execute `database/schema.sql`, then
   `database/seed.sql`. For integration tests execute copies of both scripts
   with `hostel_food_management` replaced by `hostel_food_management_test`.
   These scripts do not migrate existing tables. Hibernate validates mapped
   entities on startup and never creates or drops tables.
3. In Workbench create two local accounts with independent random passwords and
   require SSL. Grant only SELECT, INSERT, UPDATE and DELETE to `hostel_app`
   on `hostel_food_management` and `hostel_test` on `hostel_food_management_test`.
   Use exact schema grants; escape underscores in SQL grant patterns.
4. Set process variables according to `.env.example` using your IDE or shell.
   The example is a reference, not an automatically loaded file. Database passwords
   are required; Firebase is not needed. On a fresh installation skip `local-env.ps1`.
5. Run `.\mvnw.cmd verify` and `.\mvnw.cmd spring-boot:run` (Unix: `./mvnw`).
   The executable is `target/digital-hostel-food-management-0.1.0-SNAPSHOT.jar`.
   For non-local MySQL configure a trusted certificate and `DB_SSL_MODE=VERIFY_IDENTITY`.

## Database overview

| Area | Tables and relationships |
| --- | --- |
| Accounts | `users` links one-to-one to `students` or `staff`; `audit_logs` records actions. |
| Menu | `meal_types` holds timing defaults. `meal_sessions` is unique by date and type. `food_menus` holds one JSON item list per session. |
| Demand | `meal_selections` stores SELECTED or SKIPPED; a missing row means not selected. |
| Collection | `qr_sessions` allows one active token hash per session. `meal_attendance` allows one result per student/session, with a QR reference or staff identity and reason for collection. |
| Feedback | `complaints` supports staff assignment. `feedback` allows one rating (1–5) per student/session. |
| Waste | `food_wastage` stores kilograms to three decimal places; distributed plus leftover must equal prepared. |
| Messaging | `notifications` supports unique event keys, `notification_recipients` tracks delivery/read state and `device_tokens` stores push registrations. |

Application dates use Asia/Kolkata. MySQL connections use +05:30. Seed data is
limited to Breakfast, Lunch and Dinner with configurable default timings.

```sql
USE hostel_food_management;
SHOW TABLES;
SELECT meal_name, default_start, default_end FROM meal_types;
```

## Verification and troubleshooting

`DatabaseIntegrationTest` starts the web context, checks JPA reads and time zone,
and checks unique session, foreign key and event deduplication constraints. Tests
run in rolled-back transactions against the test schema. Reports are in
`target/surefire-reports/`.

- Connection refused: verify the server and port with `SELECT VERSION(), @@port;` in Workbench.
- Access denied: check account, schema grants, TLS and environment variables.
- Missing table: apply both scripts to the correct schema before starting.
- Java release 21 unsupported: check `.\mvnw.cmd -version` and `JAVA_HOME`.
- Missing Thymeleaf template directory: expected until Phase 2.
