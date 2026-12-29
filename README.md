# Digital Hostel Food Management System

MCA project for advance meal selection, collection verification and food waste tracking.
Phase 2 adds HostelBite, a Spring Security sign-in portal and three read-only
MySQL-backed dashboards. Account administration and meal entry start in Phase 3.

## Run on the configured Windows machine

Start the MySQL 8.0 server on 127.0.0.1:3306. In PowerShell:

```powershell
cd 'D:\final year project mca\digital-hostel-food-management'
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -Command '. .\local-env.ps1; .\mvnw.cmd verify'
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\start-admin.ps1 -FirstAdmin
```

The policy applies to that PowerShell process only. The helper selects the local
Microsoft JDK 21 and loads Windows user-encrypted database credentials from
`%LOCALAPPDATA%\HostelFood\hostel_app.xml` and `hostel_test.xml`. They are bound
to the current Windows account and computer. Do not copy them into Git.

Enter a valid email and a new password (at least 12 characters, at most 72 UTF-8 bytes).
Visit http://127.0.0.1:8081/login after startup. Only the first admin is created.
Stop with Ctrl+C. For subsequent launches use:

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\start-admin.ps1
```

## Sign-in and permissions

On other machines set `HOSTEL_ADMIN_EMAIL` and `HOSTEL_ADMIN_PASSWORD` only for the first
startup via the process environment. No default password or public registration is provided.
Restart without these variables. If an administrator exists, bootstrap does not reset it.
Do not run simultaneous bootstrap processes. The optional `HOSTEL_REMEMBER_KEY` must be
a random secret of at least 32 characters; otherwise remembered sign-ins expire on restart.
For deployment serve over HTTPS, enable secure session cookies and configure forwarded
headers only behind a trusted proxy.

| Route | Access and behavior |
|---|---|
| GET /login | Sign-in form, password visibility and administrator contact instructions |
| POST /login | Email (`username`), password, optional `remember-me`, CSRF token |
| GET / | Redirect to login or the current user's dashboard |
| GET /student/dashboard | Own menu status, recorded attendance and notifications |
| GET /staff/dashboard | Kitchen operations, demand and verification activity |
| GET /admin/dashboard?days=7 | Counts, trend and audit activity; supports 7 or 30 days |
| POST /logout | CSRF-protected sign-out and remember-cookie removal |

BCrypt cost 12. Five failed attempts lock the account for 15 minutes. Sessions
expire after 30 minutes idle. Remember me is optional for seven days; use only on
private devices. Inactive accounts lose dashboard access on the next request.
Password help is guidance; administrator resets and forced changes are pending.
Dashboard buttons are limited to available functions. Staff updates are periodic,
not push-based. Empty panels indicate absent database records.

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
- A generic login error can indicate a wrong password, temporary lock or disabled account.

`AuthenticationTest` covers role boundaries, CSRF, account lockout, session revocation,
remember-me and admin initialization. To also run the Chrome suite, use an otherwise
empty isolated test schema with only the three seeded meal types. Install Chrome and
Node.js and run in PowerShell:

```powershell
npm.cmd install --prefix "$env:TEMP\opencode\hostel-ui" playwright-core@1.66.1
$env:NODE_PATH="$env:TEMP\opencode\hostel-ui\node_modules"
$env:HOSTEL_BROWSER_TEST='true'
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -Command '. .\local-env.ps1; .\mvnw.cmd verify'
```

`BrowserTest` temporarily inserts synthetic users and meals in the test schema and
cleans up its own rows. Screenshots are written to `target/screenshots/`.
Test viewport widths are 1440, 768, 390 and 320 CSS pixels.

### Local assets

Bootstrap 5, Bootstrap Icons, Chart.js and Plus Jakarta Sans are served locally
with licenses in `src/main/resources/static/vendor`. Food photos:
[dining](https://images.unsplash.com/photo-1585937421612-70a008356fbe) and
[salad](https://images.unsplash.com/photo-1512621776951-a57141f2eefd) from Unsplash.
