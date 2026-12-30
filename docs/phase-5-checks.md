# Phase 5 acceptance checks

Use an isolated test deployment for demonstrations. Verification immediately
records a real collection. Set up a published meal with three active students
who selected before the deadline. Use separate browser profiles for staff and
students. Wait for the configured QR window.

1. Open **Verify meals** as staff and **Collect meal** as the first student.
   Choose the same meal. Show the student's pass to the staff camera.
   Confirm the success message, roll number, time and QR entry in attendance.
2. Attempt a repeat scan. Confirm there is still one attendance row and that
   the resident no longer appears in the manual list.
3. Generate a counter code and revoke it. The second student's scanner should
   reject it. Generate a fresh code, scan it as that student and check history.
4. Deny camera permission. Staff can verify the third student's ID and enter
   a reason manually. Cancel the confirmation first, then confirm and check
   the manual reason under Recent collections.
5. Check that a skipped student cannot collect. Verify that credentials for
   another meal and codes older than 60 seconds are rejected. Refresh after
   the window ends; collection controls should disappear.
6. Review staff/admin attendance and student history. Confirm that closing
   the session does not replace collected records with missed records.

The Maven browser test uses a canvas camera stream containing a real student
QR image. It exercises browser decoding, POST and database recording. It does
not test a physical lens, permission prompt or phone network. Browser output
is in `target/browser.log`, with screenshots under `target/screenshots/`.
