# Phase 3 acceptance checks

Run the automated suite using the instructions in the README. Use the isolated
test database for synthetic accounts. For a live walkthrough use only accounts
and menus intended for the hostel. All dates below are in Asia/Kolkata.

| Check | Steps | Expected result |
|---|---|---|
| Access | As a student, open `/admin/students` and try to publish a menu. | Neither the directory nor the admin operation is available. |
| Create | As admin, add one student and one staff member. | Details open with the correct role and identifiers. Password fields are blank. |
| Duplicate | Try the same roll number or employee ID with another email. | The form reports a duplicate and a second profile is not created. |
| Search | Search by roll number and combine hostel, department and status filters. | The matching student appears. Clear restores the list. |
| Status | Set a student to Inactive while they are signed in elsewhere. Refresh their dashboard. | Access is revoked. Change back to Active before testing sign-in. |
| Reset | Set a temporary password, then sign in as its recipient. | Profile requires a password change. After changing it, sign in again using the replacement. |
| Profile | Edit the phone number. | Reopening the profile shows the new number; identity and role are read-only. |
| Defaults | Change a meal's times and lead minutes, then open an empty future slot. | The slot uses the new defaults. Already scheduled sessions retain their hours. |
| Schedule | Set the QR end after meal service ends. | The edit is rejected. Check the saved schedule before retrying. |
| Draft | Enter dishes on separate lines, review the preview, and save a future draft. | Admin sees a draft; other roles do not see the dishes. |
| Publish | Publish the week twice. | The first action publishes eligible drafts; the second publishes zero. Active students receive an in-app update. |
| Future edits | Edit and republish a menu. Disable it, enable it, then cancel it. | Availability changes without creating another session for the slot. |
| Historical protection | View yesterday's menu and attempt a direct edit. | Editing is locked. |
| Responsive navigation | Open each role's menu, switch day/week and use category buttons. | Mobile navigation collapses; the chosen date and meal list update without horizontal page overflow. |

Automated evidence: `target/surefire-reports/` and `target/screenshots/`.
Screenshot names follow `<page>-<width>.png`. The Chrome run uses synthetic
data; the production dashboard will reflect only the live database.
