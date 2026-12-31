# Food logs and reports: manual checks

Use the test installation for example weights. Use measured quantities on the live server.

1. As staff, choose **Food log** and a date with a closed published meal.
   Active, cancelled and draft meals must not be editable. Check a date with
   no closed meals for the empty state.
2. Enter 10.000 kg prepared and 9.000 kg distributed. Expect 1.000 kg and
   10.0% left over. Enter 11 kg distributed: the form must block submission.
   Restore 9, add a note and save. Reload to check persistence.
3. Open the saved entry in two tabs. Correct it in one tab and submit the
   older tab. Expect a conflict message and the newer values to be retained.
4. As administrator, open **Food reports** and select the same date, Daily
   and the meal. Compare selected, collected and missed counts against meal
   attendance. Walk-ins are already included in collected.
5. Compare Weekly and Monthly totals, including a day without kitchen logs.
   Missing weights should show dashes. Meals without logs still count toward
   attendance. Check that weekly filters start on Monday.
6. Open both downloads. Verify the selected period, meal, totals and blank
   missing weights in Excel. Check PDF page headers on a longer report.
7. Verify students cannot access either page, staff cannot download admin
   reports and admins cannot submit staff entries.

The browser suite generates `target/screenshots/food-{log,report}-{width}.png`
and `target/sample-food-report.{pdf,xlsx}` with isolated test data.
