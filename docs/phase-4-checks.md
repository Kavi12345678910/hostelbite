# Phase 4 acceptance checks

Use the test database for demonstrations. On the live system, saving a choice
changes kitchen demand and an uncollected selection becomes a missed meal.

1. As a student, open **Meal selection**. Confirm the next open date and
   compare the menu and cutoff with the administrator's schedule (IST).
2. Select a meal, skip another if available, and save. Reload and verify the
   decisions. Changing weeks should move the date by seven days.
3. As staff, open **Meal demand** for that date. Check the selected portion
   count, search by roll number and filter by status. Search should narrow
   only the rows. Change a decision before cutoff and refresh the roster.
4. As staff or admin, open **Meal attendance** for the same date. A confirmed
   selection should be pending; a skipped meal should be absent.
5. At the deadline, verify that the choice is locked. After service ends,
   allow one scheduler cycle (about 30 seconds) and refresh. Only selected
   meals without a collection should become missed.
6. As the student, open **Meal history**. Select the month and date, check
   the records, and compare the percentage with collected / (collected + missed).
   A dash means there are no completed records.

`MealWorkflowTest` exercises time boundaries and existing collections using
a fixed clock. `BrowserTest` records desktop and mobile screenshots under
`target/screenshots/`. Collection entry is planned for Phase 5.
