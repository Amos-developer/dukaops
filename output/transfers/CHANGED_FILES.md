# Changed files

## Backend

- `dukaops-backend/src/main/java/com/dukaops/backend/transfer/TransferController.java` — transfer list/detail/options, request, approve, dispatch, receive and cancel endpoints.
- `dukaops-backend/src/main/java/com/dukaops/backend/transfer/TransferRequests.java` — validated request, action and receipt payloads.
- `dukaops-backend/src/main/java/com/dukaops/backend/transfer/TransferService.java` — role/tenant/branch checks, workflow, source availability, atomic movements, retry protection, history and audit events.
- `dukaops-backend/src/main/java/com/dukaops/backend/transfer/TransferErrors.java` — useful transfer rejection messages in production responses.
- `dukaops-backend/src/main/java/com/dukaops/backend/Config/SecurityConfig.java` — operator-only transfer endpoints and Owner/Admin-only approval.
- `dukaops-backend/src/main/java/com/dukaops/backend/product/ProductService.java` — protects products referenced by transfer history.
- `dukaops-backend/src/main/resources/db/migration/V20__branch_stock_transfers.sql` — additive transfer, item and event tables with tenant-consistent relationships.
- `dukaops-backend/src/test/java/com/dukaops/backend/transfer/TransferIntegrationTest.java` — 16 workflow, stock, validation, access, rollback, retry and concurrency tests.

## Frontend

- `dukaops-frontend/src/views/InventoryPage.jsx` — Stock/Transfers tabs, Staff stock-only view and correct movement labels.
- `dukaops-frontend/src/views/TransfersTab.jsx` — list, detail, request form, approval, dispatch, partial receiving and cancellation controls.
- `dukaops-frontend/src/styles/transfers.css` — responsive transfer styling in existing app colours.
- `dukaops-frontend/src/views/StockMovementsPage.jsx` — transfer-in/out filters and labels.
- `dukaops-frontend/src/styles/movement-page.css` — wraps the additional filters on narrow screens.
- `dukaops-frontend/src/services/stockMovementTypes.js` — shared labels for stock receipts, sales, adjustments and transfers.
- `dukaops-frontend/src/services/api.js` — transfer requests, source options, filters and error messages.
- `dukaops-frontend/src/services/api.test.js` — operation keys, receipt quantities, filters and errors.
- `dukaops-frontend/src/services/permissions.js` — transfer operator and approval permission helpers.
- `dukaops-frontend/src/services/permissions.test.js` — transfer role checks alongside existing permission tests.
- `dukaops-frontend/src/views/HelpPage.jsx` — role-appropriate transfer workflow guidance.
- `dukaops-frontend/scripts/screenshots/studio.jsx` — development-only fixtures for inspecting transfer states and incoming/outgoing role controls.

## Documentation

- `README.md` — workflow, access matrix, API, migration, retry and stock behaviour.
- `output/transfers/README.md` — usage, scope, verification and suggested commit message.
- `output/transfers/CHANGED_FILES.md` — this manifest.

## Verification

- 115 backend tests passed, including 16 transfer integration tests and concurrent dispatch/receipt and reverse-direction transfer checks.
- 22 frontend tests and production build passed.
- Desktop and phone page/form review passed. Manager dispatch and receiving are separated by branch direction; Admin approval and Staff restrictions were checked.
- Movement filters fit a 320-pixel viewport. Browser review used demonstration records and submitted no live transfers.
- Existing sidebar structure retained. Generated test build files are excluded from source changes.
- Docker backend and frontend rebuilt and recreated successfully. The port 5174 frontend contains the Transfers screens; the port 8001 API reports UP and permits the frontend origin. Transfer endpoints require sign-in and the backend has zero restarts.
- Migration V20 applied successfully. Existing business, user, sales, product, stock-record, movement, purchase and purchase-event counts and the stock quantity total are unchanged. The isolated test database and temporary build output were removed.
