# Customer-linked sales

Customers now have real order counts, completed-purchase totals, last-purchase dates, and paginated purchase history. Active customers can be selected at checkout; walk-in sales remain available. Owner/Admin can explicitly link older, unlinked sales while preserving the original sale name and phone snapshots. Names or phone numbers never automatically associate transactions.

Owner/Admin manage customer records and see business-wide history and spending. Manager/Staff can search active customers by name or phone at checkout for a branch they can access. Checkout search returns only ID, name and phone; it exposes no spending, email, address or notes. Operational roles cannot manage customer records or link historical sales.

Total spending includes completed linked sales only. Pending and cancelled orders remain visible in history without increasing spending. Editing or deactivating a customer preserves associations. Repeated checkout submissions and concurrent linking cannot duplicate a purchase or reassign a sale to another customer.

## Backend files

- `dukaops-backend/src/main/resources/db/migration/V21__link_customers_to_sales.sql` — nullable tenant-consistent customer links, checkout retry payloads and history index; existing sales are unchanged.
- `dukaops-backend/src/main/java/com/dukaops/backend/sales/SalesOrder.java` — customer association and checkout retry payload.
- `dukaops-backend/src/main/java/com/dukaops/backend/sales/SalesService.java` — verified customer checkout, branch locking, retry checks, restricted customer search, explicit historical linking and sale ID search.
- `dukaops-backend/src/main/java/com/dukaops/backend/sales/SalesCustomerController.java` — checkout customer choices, unlinked sale listing and historical association endpoints.
- `dukaops-backend/src/main/java/com/dukaops/backend/sales/dto/CheckoutRequest.java` — optional customer ID and validated checkout fields.
- `dukaops-backend/src/main/java/com/dukaops/backend/sales/dto/SalesOrderResponse.java` — linked customer ID, branch name and original contact snapshot.
- `dukaops-backend/src/main/java/com/dukaops/backend/sales/dto/SalesOrderDetailResponse.java` — linked customer ID in sale details.
- `dukaops-backend/src/main/java/com/dukaops/backend/contact/CustomerReadService.java` — customer directory, accurate totals, filters, sorting and history.
- `dukaops-backend/src/main/java/com/dukaops/backend/contact/CustomerSummaryService.java` — total/active customers and completed linked spending.
- `dukaops-backend/src/main/java/com/dukaops/backend/contact/ContactController.java` — enriched customer responses and history endpoint; supplier endpoints retained.
- `dukaops-backend/src/main/java/com/dukaops/backend/contact/CustomerErrors.java` — useful customer and sale action errors.
- `dukaops-backend/src/main/java/com/dukaops/backend/contact/dto/CustomerResponse.java` — customer profile and aggregate response.
- `dukaops-backend/src/main/java/com/dukaops/backend/Config/SecurityConfig.java` — Owner/Admin-only historical sale association and unlinked-sale listing.
- `dukaops-backend/src/test/java/com/dukaops/backend/contact/CustomerSalesIntegrationTest.java` — 19 role, tenant, branch, history, spending, retry, concurrency and database-integrity tests.

## Frontend files

- `dukaops-frontend/src/views/CustomersWorkspace.jsx` — customer directory, profile, editing, status, purchase history, sale details and explicit historical linking.
- `dukaops-frontend/src/components/sales/SaleCustomerPicker.jsx` — optional active-customer search and selection at checkout.
- `dukaops-frontend/src/views/SalesPage.jsx` — customer-linked checkout, stable retry keys, actual business currency, profile links for administrative roles and refreshed totals after a sale.
- `dukaops-frontend/src/views/ContactsPage.jsx` — customer workspace integration while keeping Suppliers/Purchases and existing role navigation.
- `dukaops-frontend/src/styles/customers.css` — app-colour customer layouts, phone forms and checkout sizing.
- `dukaops-frontend/src/services/api.js` — customer/history/search/linking requests and useful rejection messages.
- `dukaops-frontend/src/services/api.test.js` — filters, paging, branch scope, explicit linking and conflict responses.
- `dukaops-frontend/src/services/permissions.js` — customer administration versus checkout selection permissions.
- `dukaops-frontend/src/services/permissions.test.js` — role checks for customer profiles and checkout.
- `dukaops-frontend/src/views/HelpPage.jsx` — role-appropriate purchase-history and linking guidance.
- `dukaops-frontend/scripts/screenshots/studio.jsx` — demonstration customer/profile/history/checkout fixtures and offline preview queries.

## Documentation

- `README.md` — brief feature description updated; the professional project overview stays short.
- `output/customers/CHANGED_FILES.md` — this file list and verification record.

## Verification

- Clean backend build: 134 tests passed, including 19 new customer/sales integration tests.
- Frontend: 28 tests and production build passed.
- Actual React screens reviewed on desktop and a 390-pixel phone viewport: directory, profile, editing, historical-link selection, completed-history filtering, sale details and Staff customer selection.
- Checkout phone layout has no horizontal overflow. Owner/Admin access and Manager restrictions checked; browser review reported no warnings or errors.
- Preview interactions used demonstration data and submitted no live sales or customer associations.
- Docker backend/frontend rebuilt and started using the Windows PostgreSQL starter. The running frontend includes customer history and checkout selection; API health is UP, frontend access checks pass, and backend restart count is zero.
- Migration V21 applied successfully. Existing record counts, sales/payment amounts, stock quantities and historical customer associations are unchanged. The isolated test database and temporary build output were removed.

Suggested commit message:

```text
feat: link customers to sales with purchase history and role-based access
```

The earlier `Start-DukaOps.ps1` and `docker-compose.windows-db.yml` connection fixes remain in the working tree and were not changed by this feature.
