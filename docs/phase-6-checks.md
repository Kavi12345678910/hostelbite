# Phase 6 acceptance checks

Use the isolated test database for demonstration accounts. In live use, responses
notify the student and ratings are final. Run the README's full Chrome verification
command to reproduce the automated workflows.

| Check | Action | Expected result |
|---|---|---|
| New complaint | Student: open Complaints, select a category, enter subject and description and submit. | A numbered Pending item appears. |
| Isolation | Use another student or unassigned staff account to search for that number. | No matching complaint appears. |
| Assignment | Admin: find the ticket, choose Respond or assign, select In progress and an active staff member, and send a reply. | The assignee can read the complaint. The student receives a notification and sees the response. |
| Conflicting edits | Open two admin tabs. Send a reply in the first, then use the older form in the second. | The older form is rejected. |
| Closure | Admin: resolve or reject with a reason. | The final response and closing time appear. Editing is disabled. |
| Ratings | Student: collect a meal, open Meal feedback, select the meal, choose stars and submit. | The meal moves from the picker to feedback history. A second submission is refused. |
| Eligibility | Compare missed, selected but uncollected, manually collected and QR-collected meals. | Only collected and unrated meals are available. |
| Analytics | Staff or admin: filter Meal feedback by meal type and date range. | Total, distribution, averages, chart and comments agree. No student identifiers are displayed next to comments. |

`DiningTest` uses transactional MySQL records. `BrowserTest` captures student,
staff and admin pages at 1440, 768, 390 and 320 CSS pixels. Screenshots appear
in `target/screenshots/` and Maven results in `target/surefire-reports/`.
