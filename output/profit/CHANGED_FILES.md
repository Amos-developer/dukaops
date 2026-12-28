# Profit reports

Profit is a tab inside Reports. The sidebar stays unchanged.

- Filter by inclusive calendar dates in the business timezone and by branch.
- Review completed sales, cost of goods, operating expenses, profit, and margin.
- Record incurred operating expenses with a category and optional reference. Void incorrect entries with a reason while retaining their history.
- Save the product buying cost on new sale items. Later catalogue changes do not rewrite these costs.
- Flag older sales with missing costs or item details. Verified historical costs can be recorded once; unknown costs never count as zero.
- Inventory purchases and transfers are excluded from operating expenses.

## Access

| Role | Access |
| --- | --- |
| Owner / Admin | Read all business branches, record and void expenses, record verified missing sale costs. |
| Manager | Read profit, expenses, and missing costs for one explicitly selected assigned branch. |
| Staff | No Profit or Reports access. |

Branch and business restrictions are enforced by the backend as well as the interface. Writes are audited; expense retry keys prevent duplicate entries.

## Files changed

| File | Change |
| --- | --- |
| `README.md` | Brief feature-list update. |
| `Start-DukaOps.ps1` | Allow up to five minutes for a slow Docker backend startup before reporting failure. |
| `dukaops-backend/src/main/java/com/dukaops/backend/Config/SecurityConfig.java` | Restrict Profit writes to Owner and Admin. |
| `dukaops-backend/src/main/java/com/dukaops/backend/sales/SalesOrderItem.java` | Capture immutable sale cost snapshots. |
| `dukaops-backend/src/main/java/com/dukaops/backend/reports/profit/ProfitController.java` | Profit, expense, and missing-cost endpoints. |
| `dukaops-backend/src/main/java/com/dukaops/backend/reports/profit/ProfitRequests.java` | Validated expense and historical-cost inputs. |
| `dukaops-backend/src/main/java/com/dukaops/backend/reports/profit/ProfitService.java` | Scoped calculations, expense history, retry protection, and verified cost recording. |
| `dukaops-backend/src/main/java/com/dukaops/backend/reports/profit/ProfitErrors.java` | Useful rejection messages. |
| `dukaops-backend/src/main/resources/db/migration/V22__profit_cost_snapshots_and_expenses.sql` | Cost columns, immutable-cost guard, and branch expenses. |
| `dukaops-backend/src/test/java/com/dukaops/backend/reports/profit/ProfitIntegrationTest.java` | Calculations, snapshots, missing costs, dates, access, isolation, paging, retries, and concurrent writes. |
| `dukaops-frontend/src/views/ReportsPage.jsx` | Profit tab and direct tab links. |
| `dukaops-frontend/src/views/ProfitTab.jsx` | Profit summary, branch breakdown, filters, and role-aware expense and cost forms. |
| `dukaops-frontend/src/styles/profit.css` | Responsive layouts using existing app colors. |
| `dukaops-frontend/src/services/api.js` | Profit API requests and useful errors. |
| `dukaops-frontend/src/services/api.test.js` | Date and branch filters, payloads, retry keys, and errors. |
| `dukaops-frontend/src/services/permissions.js` | Profit read and management permissions. |
| `dukaops-frontend/src/services/permissions.test.js` | Profit role matrix. |
| `dukaops-frontend/src/views/HelpPage.jsx` | Profit and expense guidance. |
| `dukaops-frontend/scripts/screenshots/studio.jsx` | Isolated previews for roles and incomplete historical costs. |
| `output/profit/CHANGED_FILES.md` | Change list and verification record. |

## Verification

- All 145 backend tests passed, including 11 Profit integration tests, with no failures or skipped tests. Tests used a separate temporary database, which was removed afterward.
- All 33 frontend tests passed.
- Frontend production builds and both Docker image builds passed.
- Desktop and phone-size previews verified the summary, expense form, incomplete-cost warning, verified-cost form, assigned-branch Manager view, and Staff restrictions. The phone layout had no page-wide horizontal overflow.
- Docker frontend returned HTTP 200 and served the Profit interface with the correct backend address. API health returned `UP`; the backend had zero restarts, and the frontend origin was allowed for Profit expense requests.
- Migration V22 succeeded against the existing Windows PostgreSQL database. Existing user, branch, product, sale, payment, purchase, transfer, linked-sale counts, sales totals, and stock quantities matched the pre-update baseline.
- No live expenses or historical costs were entered during verification. All 11 existing sale items retained unknown historical costs instead of receiving today's catalogue costs.
- The startup helper completed successfully after its backend wait limit was increased to five minutes for slower Docker startup.

Open: `http://localhost:5174/reports?tab=profit`.

## Suggested commit

`feat: add branch profit reports with sale cost snapshots and expenses`
