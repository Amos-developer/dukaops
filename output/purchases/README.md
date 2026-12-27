# Purchases under Suppliers

Open Customers & suppliers → Suppliers → Purchases. No additional sidebar item is added. Managers use the existing navigation entry, labelled Suppliers, to open their purchase workspace.

Owner and Admin can create orders for active suppliers and branches, enter ordered quantities and unit costs, receive deliveries, record supplier payments, and cancel orders that have not received deliveries or payments. Managers can view and receive purchases only for their assigned branches. Staff cannot access purchases. Backend checks enforce these rules independently of the interface.

Creating an order does not add stock. Open the order and choose Receive for each arriving delivery. Partial deliveries remain open; receiving the final quantities marks the order Received. Each receipt updates inventory and movement history together. Do not separately enter the same delivery through the general Inventory receiving form.

Record payment logs a payment already made; it does not send money. Partial payments are supported up to the order balance. Order details retain costs, received quantities, payment references, dates and actors. Search, branch/status filters and ten-record pages keep the list manageable.

Migration V19 adds the purchase tables and tenant-consistent relationships. Existing business data is retained. Submitted orders cannot be edited, and payment reversal, purchase returns, taxes and shipping charges are outside this version. Receiving preserves the product catalogue cost; purchase unit costs are recorded independently. Products referenced by purchases must be archived instead of deleted.

Commit message:

```text
feat: add role-aware purchases under Suppliers with stock receipts and payments
```

Verification: 99 backend tests and 18 frontend tests passed, along with the production build and desktop/phone page review. Docker was rebuilt and restarted; the app is available at http://localhost:5174 and the API health is UP on port 8001. Migration V19 is applied, existing record counts are unchanged, and the temporary test database was removed.

See CHANGED_FILES.md for the file list and verification details.
