# Phase 7 acceptance checks

Use separate browser profiles for student, staff and administrator. For
demonstrations use an isolated installation with its own test accounts.

1. Publish a future meal. Check **Notifications** as a student. Filter by
   **Menu update**, mark the item read, then unread. Confirm another student's
   status is independent. **Mark all as read** clears the whole personal badge.
2. Enable reminders in **Meal timings**. Use a published meal with a deadline
   within 30 minutes and service starting later. Leave one student undecided,
   select for another and skip for a third. Within two scheduler ticks only
   the undecided student should receive a deadline reminder. Follow **Choose
   meals** and verify the date. Refresh again to check for duplicates.
3. Set the service reminder lead to cover the time until service starts.
   Check that only selected students without attendance get a service alert.
   With zero lead, delivery begins at the start. Disabled reminders, cancelled
   sessions and unpublished menus should generate no new reminders.
4. File a complaint. Check the administrator inbox, assign it to staff and
   reply. Confirm the assignee and author see their respective alerts and
   other students cannot see them.
5. Repeat at 1440, 768, 390 and 320 px. Check the menu badge, unread filter,
   empty state and links. Browser captures are in `target/screenshots/`.

## Optional Firebase Cloud Messaging

In-app delivery works with `FCM_ENABLED=false` (default). For push:

1. Register a Firebase Web app, enable the Cloud Messaging HTTP v1 API and
   FCM Registration API, and generate a Web Push certificate key pair.
2. Set environment variables `FCM_PROJECT_ID`, `FCM_WEB_API_KEY`, `FCM_APP_ID`,
   `FCM_SENDER_ID` and the **public** `FCM_VAPID_KEY` from that project.
   Set `GOOGLE_APPLICATION_CREDENTIALS` to a service account JSON file outside
   the repository with permission to send FCM messages. Set `FCM_ENABLED=true`
   and restart the application. Never put the private key in browser assets.
3. On HTTPS or localhost, open Notifications on a personal device and click
   **Enable push**. Grant permission. Publish a menu in another browser and
   verify that the generic alert opens the authenticated inbox. Use **Disable
   push** before sharing the device; subscriptions persist after sign-out.
4. Push runs after the inbox transaction commits. Network failures do not
   roll back messages. Push is best effort, without persistent retries.
   The test profile disables live sends; `FirebasePushTest` mocks HTTP.

Firebase JS SDK 12.6.0 compat files are served locally from `static/vendor`
with the accompanying `firebase-LICENSE.txt`.
