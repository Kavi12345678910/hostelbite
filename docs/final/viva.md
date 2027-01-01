# HostelBite · Viva and demonstration

## Opening statement

HostelBite answers three questions separately: how many students planned to
eat, how many collected a meal, and how much prepared food remained. Keeping
these records separate lets the kitchen compare its plan with actual service,
including exceptions, without changing the original count.

## Seven-minute demonstration

Use the isolated demonstration environment for writes. For a read-only viva,
use the screenshots, sample exports and existing closed sessions.

1. **0–1 min:** Show the three dashboards. Explain who can change menus,
   approve exceptions and view private complaints.
2. **1–2 min:** Publish a future meal, select it as a student, and show the
   change in demand. Explain why the selection deadline is checked by the server.
3. **2–3 min:** Use a separately prepared active session; show a selected
   student pass or counter confirmation. Show why a skipped student needs
   explicit staff approval. Avoid exposing real tokens or student records.
4. **3–4 min:** Show a collected meal, submit a three-star rating and show
   three stars in history. Follow one complaint from assignment to reply.
5. **4–5 min:** Open Notifications and demonstrate read/unread. Explain the
   deadline and service reminder audiences.
6. **5–6 min:** Use a closed session to demonstrate a 10 kg / 9 kg example.
   Compare the 1 kg leftover with the 10% rate and export a report.
7. **6–7 min:** Show the ER model, test results, limitations and future work.

## Likely questions

1. **Why use a meal session instead of a date alone?** Breakfast and dinner on
   the same date have different deadlines, dishes, attendance and QR windows.
2. **How is a skipped meal different from no decision?** A skip is a stored
   decision. No decision has no selection row and can trigger a reminder.
3. **Why Java and Spring MVC?** Transactions, validation and access control
   fit the workflows; Thymeleaf renders the UI without a separate front-end server.
4. **Why JPA and JDBC together?** Account persistence uses mapped entities;
   SQL gives explicit control over locking, joins and reporting aggregates.
5. **What stops a duplicate collection?** The service locks the meal, checks
   attendance again and relies on a unique student/session constraint.
6. **Does a QR prove physical presence?** No. Counter codes can be shared.
   Staff oversight and identity checks still matter.
7. **Why not change a skip to selected during manual collection?** That would
   rewrite the original demand and conceal the exception from reports.
8. **Why is hashing a password different from encrypting it?** BCrypt checks
   a submitted password against a salted one-way verifier. The original password
   is not retrieved. Tokens instead have high random entropy and limited validity.
9. **What does CSRF protection do?** A valid form token is required in addition
   to the session cookie for state-changing browser requests.
10. **How are simultaneous changes handled?** Selection updates compare the
    original value under a lock. Food entries compare an audit-derived revision.
11. **Why not use double for weights?** BigDecimal and DECIMAL(10,3) preserve
    gram-level decimal quantities in the authoritative calculation.
12. **How is the monthly percentage calculated?** Divide total leftovers by
    total prepared weight and multiply by 100. Do not average individual rates.
13. **What if the denominator is zero?** The rate is undefined and shown as
    a dash. An unlogged session still contributes to attendance.
14. **How do reminders avoid duplication?** A unique event key identifies the
    scheduled target. A unique recipient pair prevents repeat delivery.
15. **What if Firebase is unavailable?** The committed inbox record remains.
    Push is an optional, best-effort hint.
16. **What happens after a server restart?** Sessions and personal passes may
    need renewal. Persisted choices, attendance and food entries remain in MySQL.
17. **Have you proved waste reduction?** No. That needs comparable measured
    before/after data. The software provides the measurements and comparison.
18. **What would you add next?** Dish-level weights and serving standards,
    a cost model, and a measured pilot before recommending predictive quantities.
