# Phase 5 acceptance checks

Use an isolated test deployment for demonstrations. Set up a published meal
with two students who selected it and a third who did not.
Use separate browser profiles for staff and
students. Wait for the configured QR window.

1. Open **Verify meals** as staff and **Collect meal** as the first student.
   Choose the same meal. Show the student's pass to the staff camera.
   Confirm the success message, roll number, time and QR entry in attendance.
2. Attempt a repeat scan. Confirm there is still one attendance row and that
   the resident no longer appears in the manual list.
3. Generate a counter code and revoke it. The second student's scanner should
   reject it. Generate another code. After two minutes, scan it as the second student,
   cancel, and verify attendance is unchanged. Rescan, choose Confirm collection
   and check history for COLLECTED. Advance demand should not change.
4. The third student should see staff approval instructions, no camera and no
   QR pass. Check the NOT SELECTED label in the staff dropdown. Verify ID and
   enter a reason. Cancel first, then approve and check Recent collections.
   Confirm that attendance increases while selected portions stay unchanged.
   Repeat for a skipped meal.
5. Edit QR validity during service. Check that the original code follows the
   revised closing time. Wrong-meal codes and scans after closing must fail.
   Staff can still verify manually until service ends. Check that an expired
   counter code stays invalid after reopening.
6. Review staff/admin attendance and student history. Confirm that closing
   the session does not replace collected records with missed records.

The Maven browser test uses canvas camera streams containing actual student
and counter QR images. It exercises decoding, cancellation, confirmation,
POST and database recording. It does
not test a physical lens, permission prompt or phone network. Browser output
is in `target/browser.log`, with screenshots under `target/screenshots/`.
