# Digital Hostel Food Management System

MCA project for advance meal selection, collection verification and food waste tracking.
HostelBite provides Spring Security sign-in, three role dashboards, student and staff
directories, personal profiles, meal timings, weekly planning, meal selection,
attendance, complaints, meal feedback, personal notifications, food logs and reports backed by MySQL.

## Phase 9 · Release 1.0.0

[Project report](docs/final/HostelBite.pdf) · [Editable Word copy](docs/final/HostelBite.docx) ·
[Runbook](docs/final/deployment.md) · [Viva preparation](docs/final/viva.md) ·
[Verification evidence](docs/final/results.md)

## Run on the configured Windows machine

Start the MySQL 8.0 server on 127.0.0.1:3306. In PowerShell:

```powershell
cd 'D:\final year project mca\digital-hostel-food-management'
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -Command '. .\local-env.ps1; .\mvnw.cmd verify'
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\start-admin.ps1
```

The policy applies to that PowerShell process only. The helper selects the local
Microsoft JDK 21 and loads Windows user-encrypted database credentials from
`%LOCALAPPDATA%\HostelFood\hostel_app.xml` and `hostel_test.xml`. They are bound
to the current Windows account and computer. Do not copy them into Git.

Visit http://127.0.0.1:8081/login after startup. Stop with Ctrl+C.
Only on a new installation without an administrator, append `-FirstAdmin` to
the launcher command. Enter a valid email and a new password (at least 12
characters, at most 72 UTF-8 bytes).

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
After verifying the user's identity, administrators can set a temporary password.
The user must replace it at sign-in. Previous sessions are rejected on their next
request. Passwords are never displayed in the directory or sent through notifications.
Dashboard buttons are limited to available functions. Staff updates are periodic,
not push-based. Empty panels indicate absent database records.

## Phase 3: manage residents, staff and meals

The existing Phase 1 database is sufficient. Keep the current administrator account.
Stop a previous launcher with Ctrl+C and run `start-admin.ps1` without `-FirstAdmin`.

| Page | How to use it |
|---|---|
| `/admin/students` | Search by name, email or roll number. Filter by hostel, department or status. Add a student or select Manage to see details and history. |
| `/admin/staff` | Search by name, email or employee ID. Manage staff status, details, passwords and verification history. |
| `/profile` | View your own details, update a phone number or change your password and sign out. |
| `/admin/timings` | Set default start/end times, selection lead and reminder values by meal. Existing sessions keep their schedules. |
| `/admin/menu` | Navigate weeks, select a date or switch views. Choose Add menu, enter one dish per line, and review the preview. Save a draft or publish. |
| `/student/menu`, `/staff/menu` | View released menus by day or week, jump to a date and filter by meal. |

Administrator forms POST to `/admin/{students|staff}/save` and
`/admin/{students|staff}/{id}/reset` using the **user ID**. Self-service forms
POST to `/profile` and `/profile/password`. Use 7–15 phone digits, optionally
preceded by +. Email addresses, roll numbers and employee IDs must be unique.

The meal editor (`/admin/menu/edit?date=YYYY-MM-DD&type=ID`) submits to
`/admin/menu`. Start must be in the future. All service and QR times refer to
the same day in Asia/Kolkata. The selection deadline can be on a previous date.
Check the calculated deadline before publishing, especially for same-day meals.
The QR window must fall inside service hours. Adjust individual dated sessions
in this editor; `/admin/timings` supplies defaults for new slots.

**Publish week** (`POST /admin/menu/publish`) publishes only upcoming, enabled drafts
in the Monday–Sunday week. Single publication and week publication write in-app
updates to active students' inboxes. Published menus require explicit republication
when edited. Disable temporarily to hide a session, or cancel to retain the row
and remove it from service. Started and closed sessions cannot be edited.
See Phase 7 for automatic reminders and optional browser push.

## Phase 4: selections, demand and attendance

The existing schema and accounts are reused. Restart the packaged app with
`start-admin.ps1` (without `-FirstAdmin`) after building the new version.

| Method and route | Behavior |
|---|---|
| GET `/student/selection?date=YYYY-MM-DD` | Defaults to the next published meal with an open deadline. Week arrows, highlighted dates and a date picker let you plan in advance. |
| POST `/student/selection` | Save the displayed date's changes in one transaction. Form fields: date, repeated session, original and decision, plus CSRF token. Identity comes from the authenticated session. |
| GET `/student/history` | Personal monthly totals and calendar. Use `month=YYYY-MM`, `date=YYYY-MM-DD` or the meal type ID (`type`). Choosing a date filters the rows below the monthly summary. |
| GET `/staff/demand` | Portion totals and resident choices. Filter by `date`, `type`, `filter` (SELECTED, SKIPPED or NOT_SELECTED) and `q` (name or roll number). |
| GET `/staff/attendance`, `/admin/attendance` | Same filters with COLLECTED, PENDING or MISSED. Verification method and collection time come from attendance records. |

Choose **Select** or **Skip**, then **Save selections** before moving to another day.
An unanswered meal has no row. The cutoff itself is locked. The countdown is advisory;
the server checks Asia/Kolkata time after locking the meal. Changed choices replace
the existing decision. Identical retries do not add rows. Conflicting stale edits are rejected.

Demand uses one portion per confirmed selection. Unanswered counts include active
students registered by the end of the meal. Existing decisions remain on record.
Search narrows the roster only; the summary always covers the chosen meal and date.
The visible roster refreshes every 30 seconds or immediately via Refresh.
Scheduled sessions turn active at service time.
A job runs on startup and every 30 seconds after the previous run. It closes ended
published sessions and records MISSED for selected students without attendance.
Disabled and cancelled sessions are excluded. The attendance percentage is
collected / (collected + missed); pending and skipped meals are not counted.

## Phase 5: verify collection

Use **Collect meal** (`/student/collection`) or **Verify meals** (`/staff/collection`).
Pick the published meal for today. The QR start is inclusive and the end is
exclusive, in Asia/Kolkata. The default QR window spans the full meal.
Staff can change **Edit QR validity** before or during today's service. Admins
use the meal editor before service or **Edit QR validity** on the active meal
in Menu planner. Times must stay inside service hours. Changing the end time
updates an active counter code; closing the window invalidates it. Generate
a new counter code if reopening after expiry or revocation.

* **Student pass:** the student selects Show my pass. Staff check identity and
  start the camera to scan it. A successful scan records collection immediately.
* **Counter code:** staff select Generate code and display it at the counter.
  Each student who selected that meal scans from their own account and chooses **Confirm
  collection** or **Cancel**. Only confirmation records attendance. Generating a
  replacement invalidates the previous counter code. Revoke code stops it early.
* **Manual:** during service, even if the QR window is closed, staff check ID,
  choose an unserved student, enter a reason and confirm collection. The staff
  identity, reason and time are stored. Students can show their details from
  the manual verification section but cannot mark themselves served manually.

Both QR methods require an active student with a SELECTED decision for that
meal. Students who skipped or did not select must ask mess staff for manual
approval. Staff see the original choice alongside each name and should only
approve these exceptions when a spare portion is available. Attendance does
not rewrite advance choices or demand. Only one collection per student and
meal is allowed.

Both QR formats use random opaque tokens valid through the configured QR
window. Only hashes are stored in MySQL. The staff session retains its current
counter image for redisplay while the code remains active. The bounded student
pass cache is local to one application instance. Restarting invalidates outstanding
student passes; a student can generate a fresh one. A scanned pass produces a
consumed QR receipt linked to the scanning staff member. Collection writes lock
the meal and recheck active enrollment, time and attendance before recording.
Do not share live QR screenshots: a counter code does not prove physical presence.

Camera access needs permission and a secure browser context. Loopback works
on the configured PC. For separate phones use a trusted HTTPS deployment;
the default launcher listens on the PC's loopback interface only. Frames are
decoded locally with jsQR; only the token is submitted. ZXing renders QR images.
See [Phase 5 acceptance checks](docs/phase-5-checks.md).

## Phase 6: complaints and feedback

* Students open **Complaints** (`/student/complaints`) to file a categorized
  issue, track its status and view the latest reply. Search by subject or
  number and filter by category or status. Only the student who submitted
  the complaint, administrators and the assigned staff account can see it.
* Administrators use `/admin/complaints` → **Respond or assign**. Select
  In progress, Resolved or Rejected, optionally assign active staff and send
  a reply. The student receives an in-app notification. Closed complaints
  are final. An outdated form cannot overwrite a more recent update.
* Staff can read their own assignments at `/staff/complaints`. Only admins
  can send responses or change complaint status.
* Students open `/student/feedback` to select a collected meal, give it
  1–5 stars and optionally leave a comment. Both QR and manually verified
  meals qualify. Each student can submit once per meal. Students see only
  their own reviews and ratings.
* `/admin/feedback` and `/staff/feedback` show all ratings and comments
  without author details. Use meal type and date range to compare averages,
  rating distribution and paginated reviews. Filters apply to the date of
  service (IST), not the submission date. All time is the default.

Phase 6 uses the existing schema. See [acceptance checks](docs/phase-6-checks.md).

## Phase 7: notifications

Open **Notifications** (`/notifications`) to filter the personal inbox, mark
individual items read or unread, or mark the entire inbox read. The badge
refreshes every 30 seconds while the visible page is in active use.

* Publishing menus alerts active students. New complaints alert administrators;
  responses alert the submitting student and any assigned staff member.
* The scheduler checks published meals every 30 seconds (IST). Undecided
  students get a reminder `DEADLINE_REMINDER_MINUTES` before the deadline
  (default 30, range 1–1440). Selected students without attendance get a
  reminder before service. Set its lead time under **Meal timings**; zero
  means at service start. The per-meal switch controls both reminders.
* On restart, reminders can still arrive before selection closes or service
  ends. Each recipient gets one reminder per event and scheduled target time.
  The existing schema is sufficient.

See [Phase 7 checks and optional Firebase setup](docs/phase-7-checks.md).

## Phase 8: food logs and reports

* Staff open `/staff/food` after service closes. Choose a date, enter prepared
  and distributed weights in kg, and optionally record kitchen notes. The server
  calculates leftovers, checks precision to 0.001 kg and audits corrections.
  A stale edit requires reviewing the saved values before retrying.
* Administrators use `/admin/reports` for daily, Monday–Sunday or calendar-month
  summaries. Choose any date in the desired period and filter by meal. The PDF
  and Excel downloads use the applied filters. Attendance measures meal counts,
  not kilograms. Walk-ins count as collections but do not change selections.
* Reports include closed, published sessions. The waste rate is 100 times
  total leftover kg divided by total prepared kg for logged meals. Unlogged
  weights are missing, not zero. A zero denominator has no percentage.
  This measures undistributed food, not waste on students' plates.

No migration is needed. See [Phase 8 checks](docs/phase-8-checks.md).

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
   The executable is `target/digital-hostel-food-management-1.0.0.jar`.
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
  On the configured Windows computer run `Get-Service MYSQL80`; if stopped, run
  `Start-Service MYSQL80` from an administrator PowerShell. The separate `MySQL`
  service uses a different database directory.
- Access denied: check account, schema grants, TLS and environment variables.
- Missing table: apply both scripts to the correct schema before starting.
- Java release 21 unsupported: check `.\mvnw.cmd -version` and `JAVA_HOME`.
- A generic login error can indicate a wrong password, temporary lock or disabled account.

`AuthenticationTest` covers role boundaries, CSRF, account lockout, session revocation,
remember-me and admin initialization. `ManagementTest` covers account creation,
duplicate identifiers, access changes, password rotation, menu publication,
student visibility, notification delivery, schedule validation and historical locks.
To also run the Chrome suite, use an otherwise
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
`MealWorkflowTest` uses controlled times against MySQL to check deadline equality,
edits, duplicate requests, identity isolation, lifecycle transitions and missed meals.
The test profile disables the background timer so tests can drive the same service directly.
See [Phase 4 acceptance checks](docs/phase-4-checks.md) for a walkthrough.

### Local assets

Bootstrap 5, Bootstrap Icons, Chart.js, jsQR 1.4.0 and Plus Jakarta Sans are served locally
with licenses in `src/main/resources/static/vendor`. Food photos:
[dining](https://images.unsplash.com/photo-1585937421612-70a008356fbe) and
[salad](https://images.unsplash.com/photo-1512621776951-a57141f2eefd) from Unsplash.
