# Changed files

## Backend

- `dukaops-backend/src/main/java/com/dukaops/backend/purchase/PurchaseController.java` — purchase list/detail, creation, receiving, payment and cancellation endpoints.
- `dukaops-backend/src/main/java/com/dukaops/backend/purchase/PurchaseRequests.java` — validated order, receipt and payment inputs.
- `dukaops-backend/src/main/java/com/dukaops/backend/purchase/PurchaseService.java` — tenant and branch access, order costs, partial receipts, stock integration, balances, locking, retry protection and audit records.
- `dukaops-backend/src/main/java/com/dukaops/backend/purchase/PurchaseErrors.java` — useful purchase error messages in production responses.
- `dukaops-backend/src/main/java/com/dukaops/backend/Config/SecurityConfig.java` — purchase endpoints restricted to Owner, Admin and Manager.
- `dukaops-backend/src/main/java/com/dukaops/backend/product/ProductService.java` — preserves products referenced by purchase history.
- `dukaops-backend/src/main/resources/db/migration/V19__supplier_purchases.sql` — additive purchase schema and tenant-consistent foreign keys.
- `dukaops-backend/src/test/java/com/dukaops/backend/purchase/PurchaseIntegrationTest.java` — workflow, validation, role/branch/tenant isolation, retry and concurrent-operation regression tests.

## Frontend

- `dukaops-frontend/src/views/PurchasesTab.jsx` — responsive purchase list, details, order form, receiving, payments and cancellation.
- `dukaops-frontend/src/views/ContactsPage.jsx` — Suppliers Directory/Purchases tabs and manager-specific access.
- `dukaops-frontend/src/styles/purchases.css` — app-colour styling and phone layouts.
- `dukaops-frontend/src/components/layout/AppShell.jsx` — retains the existing sidebar entry and labels it Suppliers for Managers.
- `dukaops-frontend/src/services/api.js` — purchase requests, filters, retry payloads and errors.
- `dukaops-frontend/src/services/api.test.js` — receipt payload and error-message checks.
- `dukaops-frontend/src/services/permissions.js` — purchase viewing/receiving versus order/payment management permissions.
- `dukaops-frontend/src/services/permissions.test.js` — purchase and route permission checks.
- `dukaops-frontend/src/views/HelpPage.jsx` — purchase guidance and role-appropriate module links.
- `dukaops-frontend/scripts/screenshots/studio.jsx` — development-only purchase fixtures for inspecting actual page/forms by role.

## Documentation

- `README.md` — workflow, permissions, API, migration, retries and scope.
- `output/purchases/README.md` — practical usage guide and suggested commit message.
- `output/purchases/CHANGED_FILES.md` — this file list and verification record.

Generated production build files are excluded from the source change list. Docker builds from the updated source.

## Verification

- Backend: 99 tests passed, including 14 purchase integration tests. A separate temporary PostgreSQL database was used.
- Concurrent receipt retries add stock once; competing receipts cannot exceed ordered quantities; competing payments cannot exceed the order total.
- Frontend: 18 tests passed; production build passed.
- Actual React pages checked in the development studio on desktop and a 390-pixel phone viewport. Owner ordering controls, Manager delivery controls and Staff restrictions checked; no browser warnings or errors observed during the purchase form review.
- Existing tracked build output restored after verification; no unrelated generated bundle changes retained.
- Docker backend and frontend rebuilt and recreated successfully. Frontend on port 5174 contains the new purchase screens; API on port 8001 reports UP, permits the frontend origin and requires purchase sign-in. Backend restart count is zero.
- Migration V19 applied successfully. Existing business, user, sales, product, stock-record and movement counts match the counts saved before deployment. The temporary test database was removed.
