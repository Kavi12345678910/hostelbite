# Release 1.0.0 verification

Maven verify with Chrome enabled, Java 21 and isolated MySQL 8.0.46.

| Suite | Tests | Failures | Errors | Skips |
|---|---:|---:|---:|---:|
| AuthenticationTest | 9 | 0 | 0 | 0 |
| BrowserTest | 1 | 0 | 0 | 0 |
| DatabaseIntegrationTest | 4 | 0 | 0 | 0 |
| DiningTest | 6 | 0 | 0 | 0 |
| FoodTest | 7 | 0 | 0 | 0 |
| ManagementTest | 9 | 0 | 0 | 0 |
| MealWorkflowTest | 15 | 0 | 0 | 0 |
| NotificationTest | 8 | 0 | 0 | 0 |
| FirebasePushTest | 1 | 0 | 0 | 0 |

**60 passed.** Browser widths: 1440, 768, 390, 320 px.

## Main HTML response end, ms

Five sequential Chrome samples per signed-in route after one warm-up; localhost, test data, not a load test.

* `/student/history`: [57, 42, 44, 40, 43]; median 43 ms.
* `/staff/food`: [21, 23, 24, 23, 25]; median 23 ms.
* `/admin/reports`: [27, 24, 23, 30, 29]; median 27 ms.

Protected responses checked for no-store and frame restrictions. A signed-in student received the branded 403 page and returned to the student dashboard. Browser camera input and Firebase HTTP were simulated. Physical devices, hosted TLS, backup restoration and live push need site testing.
