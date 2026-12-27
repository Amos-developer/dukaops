# Inventory transfers

Open Inventory → Transfers. The Stock tab retains the existing inventory page, and no sidebar item was added.

1. Request a transfer from an active source branch to a different active destination. Select available source products and quantities.
2. Owner or Admin approves the request. Approval does not reserve or change stock.
3. Owner, Admin or the assigned source Manager dispatches the full transfer. Source stock decreases and a Transfer dispatched movement is recorded.
4. Owner, Admin or the assigned destination Manager receives each delivery. Only received quantities enter destination stock. Partial deliveries leave the rest in transit.

Do not enter a transfer delivery again through the general Add Stock form. Requests and approvals do not reserve goods, so stock is checked again at dispatch. Cancel is available before dispatch only: Owner/Admin can cancel requested or approved transfers; Managers can cancel their own pending request while retaining source access. Staff have no Transfers tab or API access.

Lists include branch/status/search filters and ten-record pages. Details show product quantities, received quantities, outstanding goods in transit and actor/time history. Movement history now labels and filters transfers in and out correctly. The interface retains the app colours and supports phone layouts.

Every operation carries a retry key. Backend role, tenant and branch checks, ordered branch locks and transactions prevent repeated movements, negative stock and over-receiving. Transfer history protects products against deletion. Migration V20 adds the transfer tables without replacing existing data.

This version supports full dispatch and partial receiving. It does not edit submitted requests, reverse a dispatch or write off lost goods. Delivery notes can describe shortages; unreceived quantities remain in transit until resolved.

Validation: 115 backend tests passed, including 16 transfer integration tests; 22 frontend tests and the production build passed. Role controls were reviewed in the actual React pages with demonstration data, including desktop, a 390-pixel phone form and 320-pixel movement filters. Database tests ran separately from the app database and the temporary database was removed.

Suggested commit message:

```text
feat: add Inventory Transfers with branch-scoped approvals and stock movements
```

Docker was rebuilt and restarted. Open http://localhost:5174/inventory?tab=transfers after signing in with an authorised role. The backend reports UP, migration V20 is applied, and existing records and stock quantity totals are unchanged.

See CHANGED_FILES.md for all changed files and deployment verification.
