# DukaOps

## Product categories

OWNER/ADMIN users manage tenant-specific categories from **Products → Manage categories**, then select a category in Add/Edit Product. Names are unique within the business (case-insensitive). Categories can be renamed, archived and reactivated. Archiving prevents new assignments without deleting existing assignments or inventory history. Select **Uncategorized** to clear an assignment. Products can be filtered by category.

Migration **V18** adds category records, nullable product assignments, a tenant/name uniqueness index and a composite foreign key preventing cross-tenant assignments. Applied migrations V1–V17 are unchanged.

Authenticated API endpoints:

- `GET /api/categories` — tenant catalogue of categories.
- `POST /api/categories` — OWNER/ADMIN only; `{ "name": "Beverages", "active": true }`.
- `PUT /api/categories/{id}` — OWNER/ADMIN only; rename/archive/reactivate with the same body.
- Product create/update requests accept optional `categoryId`; responses include it. `null` clears the assignment.
- `GET /api/categories/inventory?branchId=<optional UUID>&view=quantity` — current inventory by category; `view=value` is also supported for OWNER/ADMIN/MANAGER. Restricted users only see assigned branches, including when no branch is selected. STAFF responses never contain cost values.

Dashboard Product Mix and Reports Overview/Inventory/Products use the same reusable donut chart and API. Quantity is summed current stock; value is stock × current product cost, calculated with PostgreSQL numeric/Java BigDecimal. Unknown costs are excluded with a partial-valuation warning; sale prices are never substituted. Uncategorized and archived-category stock remain visible. This is a **current snapshot**, not historical valuation or profit, and does not follow sales date-range filters. No fake category data is seeded. Legend and management tables paginate at 10 rows.

Frontend chart tests: `node --test src/services/categoryChart.test.js` from `dukaops-frontend`. Backend category tests use the existing PostgreSQL integration infrastructure (`CategoryIntegrationTest`).

## Customer SMS — Twilio

OWNER/ADMIN users can open **Settings → Customer SMS** to send individual customer-service SMS messages to active customers with Tanzanian mobile numbers. The backend normalizes local `07…`/`06…` numbers to `+255…`. Message history is tenant-scoped and paginated at 10 records per page.

Set these environment variables **on the backend process only**, then restart it:

```powershell
$env:TWILIO_SMS_ENABLED="true"
$env:TWILIO_ACCOUNT_SID="<your account SID>"
$env:TWILIO_AUTH_TOKEN="<your auth token>"
$env:TWILIO_FROM="<your Twilio-approved number or registered sender ID>"
```

Do not commit credentials or put them in Vite variables. SMS defaults to disabled. Apply additive Flyway migration V16 through normal backend startup. Trial destination restrictions and Tanzania sender registration still apply; configuration alone does not guarantee delivery. See [Twilio Tanzania guidance](https://www.twilio.com/en-us/guidelines/tz/sms).

API (OWNER/ADMIN only):

- `GET /api/messaging/sms/configuration`: availability only, never credentials.
- `GET /api/messaging/sms?page=0`: latest messages, 10 per page.
- `POST /api/messaging/sms`: `{ "customerId": "<UUID>", "requestKey": "<unique UUID>", "message": "Your order is ready.", "authorizedContact": true }`.
- `POST /api/messaging/sms/{id}/refresh`: fetch the current delivery status from Twilio.

Keep the same request key when retrying a submission. A persisted claim prevents repeated provider calls for that key. Changed payloads require a new key. Network timeouts are recorded as `unknown`, not retried automatically: check Twilio Console before another send. `queued`/`accepted` does not mean delivered. A crash after claiming can leave `submitting`, which also needs manual reconciliation. Explicit provider HTTP 4xx rejections are recorded as `failed`; no raw provider errors or credentials are returned. The initial cap is 100 submissions per tenant per hour; Twilio usage charges still apply. There is no automatic retry, bulk marketing, automated notification scheduling, or webhook in this version. Delivery refresh uses the authenticated Twilio API. Sender identity is deployment-wide, not customizable by tenant admins.

DukaOps is a multi-tenant business management application for managing products, branch inventory, sales, staff, and business contacts from a single workspace. It combines a Spring Boot REST API with a responsive React interface.

The project is under active development. Local development uses PostgreSQL and runs the backend and frontend directly on your computer.

## Technology stack

| Layer | Technologies |
| --- | --- |
| Backend | Java 21, Spring Boot, Spring Data JPA, Spring Security |
| Database | PostgreSQL, Flyway migrations |
| Frontend | React, JavaScript, Vite, React Router, TanStack Query |
| Interface | Bootstrap, Lucide icons, custom page styles |
| Testing | JUnit, Spring Boot Test, Mockito |

## Features

- Business registration and authenticated workspace access.
- Product management with pricing, costs, and active/inactive status.
- Branch inventory, stock receipts, adjustments, and movement history.
- Sales checkout with Cash and Mobile Money payment records.
- Team management with direct account creation, roles, and branch assignments.
- Customer and supplier contact management.
- Reporting endpoints and an analytics interface.
- Business preferences, personal profiles, password changes, and notification preferences.
- A searchable Help Center with practical workspace guides.

Notification settings currently store preferences; automated alert generation and email delivery are not implemented. Subscription and billing information is explicitly unavailable. Customer-linked purchase history is not yet implemented. Supplier purchases now connect suppliers, ordered products, branch receipts, and recorded payments; a separate preferred-supplier product catalogue is not yet implemented.

## Branch transfers

Open **Inventory → Transfers**. The sidebar is unchanged, and the original inventory page is available in the Stock tab.

| Action | OWNER / ADMIN | MANAGER | STAFF |
| --- | --- | --- | --- |
| View transfers | All business branches | Source or destination is assigned | No |
| Request transfers | Any active source branch | Assigned active source branch | No |
| Approve | Yes | No | No |
| Dispatch approved transfers | Yes | Assigned source branch | No |
| Receive dispatched transfers | Yes | Assigned destination branch | No |
| Cancel before dispatch | Requested or approved | Own request, before approval, with source access | No |

Workflow: **REQUESTED → APPROVED → IN_TRANSIT → PARTIAL → RECEIVED**. Full receiving skips PARTIAL. Requesting and approving neither reserve nor change stock. Dispatch rechecks current stock and deducts the full transfer quantities with `TRANSFER_OUT` movements. Receipt adds only the quantities actually received with `TRANSFER_IN` movements; remaining goods stay in transit and are excluded from available stock. Receive deliveries from the transfer, not the general Inventory receiving form. Cancellation is unavailable after dispatch. Notes can record delivery shortages; this version does not write off missing goods, reverse dispatch, edit requests or support partial dispatch. An unresolved shortage stays visible in transit until resolved operationally.

Managers select destinations from minimal tenant branch ID/name choices without gaining access to those branches' inventory. Source product availability and every mutation remain branch-scoped. Staff cannot use transfer APIs, including direct requests. Purchase receipts and normal stock operations remain available under their existing policies.

Migration **V20** adds transfers, item snapshots and event history with tenant-consistent foreign keys. Quantities allow three decimal places. Every submitted operation requires a UUID `requestKey`; retry identical payloads with the same key. Changed payloads require a new key. Branch locks use a consistent order, and stock, movements, status and events commit together. Products referenced by transfers cannot be deleted; archive them instead.

Endpoints: `GET/POST /api/transfers`, `GET /api/transfers/options?sourceBranchId=<optional UUID>`, `GET /api/transfers/{id}`, and `POST /api/transfers/{id}/approve`, `/dispatch`, `/receipts`, `/cancel`. Lists support branch, status, search and ten-record pages. Details include permitted actions for the authenticated user. Regression coverage is in `TransferIntegrationTest`. The development studio supports `screen=transfers`, `role`, `transferStatus`, and `direction=incoming` for inspecting the real interface with demonstration data.

## Supplier purchases

Open **Customers & suppliers → Suppliers → Purchases**. The sidebar keeps its existing structure. Managers see the existing contact navigation item as **Suppliers**, opening Purchases without exposing the customer or supplier directory.

| Action | OWNER / ADMIN | MANAGER | STAFF |
| --- | --- | --- | --- |
| List and view purchases | All business branches | Assigned branches only | No |
| Create orders, record payments, cancel | Yes | No | No |
| Receive full or partial deliveries | Yes | Assigned branches only | No |
| Manage supplier directory | Yes | No | No |

Creating an order reserves no stock and does not change inventory. Receive each delivery from its purchase to update item quantities, branch stock, and stock movements in one transaction. **Do not also enter that delivery through Inventory → Receive stock.** Receiving cannot exceed the ordered quantity. Suspended branches cannot receive. Payment entries record money already paid; they do not initiate bank or mobile-money transfers. Partial payments cannot exceed the order balance. Only unpaid, unreceived orders can be cancelled; received orders and payment records remain available as history.

Purchase costs are snapshots in the business currency. Line totals round to two decimal places using HALF_UP, quantities allow three decimal places, and unit costs allow two. Receiving does not change product catalogue costs or provide historical profit accounting. This first version does not include taxes, shipping charges, purchase returns, editing submitted orders, or payment reversals. Purchase history prevents product deletion; archive products instead.

Migration **V19** adds purchase orders, items, and delivery/payment events with tenant-consistent foreign keys. Existing data and migrations remain unchanged. Authenticated endpoints are `GET/POST /api/purchases`, `GET /api/purchases/{id}`, and `POST /api/purchases/{id}/receipts`, `/payments`, `/cancel`. Create, receipt, and payment requests require a UUID `requestKey`; reuse it with the identical payload when retrying. Changes to the payload require a fresh key. Transactional locks serialize receipt/payment changes; quantities, balances, actors, movement references, and audit records are retained. List filters support branch, status, search and ten-record pages.

Backend regression coverage: `PurchaseIntegrationTest`. The development screenshot studio supports `screen=purchases&role=OWNER` (also ADMIN, MANAGER, STAFF) with demonstration records for inspecting the actual page and forms. Staff requests show their permitted inventory screen.

## Repository structure

```text
dukaops/
├── dukaops-backend/
│   ├── src/main/java/com/dukaops/backend/
│   │   ├── auth/          # Authentication, users, roles, invitations
│   │   ├── branch/        # Branches and inventory persistence
│   │   ├── contact/       # Customers and suppliers
│   │   ├── inventory/     # Stock operations
│   │   ├── product/       # Product management
│   │   ├── reports/       # Reporting queries and endpoints
│   │   ├── sales/         # Orders, checkout, items, payments
│   │   ├── settings/      # Workspace and account settings
│   │   └── tenant/        # Business identity
│   ├── src/main/resources/db/migration/
│   └── src/test/
├── dukaops-frontend/
│   └── src/
│       ├── components/    # Shared UI and application layout
│       ├── hooks/         # Query hooks
│       ├── services/      # API requests and page data
│       ├── styles/        # Shared and page-specific styles
│       └── views/         # Routed pages
└── docker-compose.yml
```

## Local development

### Prerequisites

- JDK 21 with `JAVA_HOME` pointing to the JDK installation directory.
- Node.js compatible with Vite 6 and npm.
- A running PostgreSQL instance, normally on port `5432`.
- Git. Maven is supplied through the project wrapper.

### 1. Clone the repository

```powershell
git clone https://github.com/Amos-developer/dukaops.git
cd dukaops
```

### 2. Create the database

Using pgAdmin's Query Tool connected to an existing database, run:

```sql
CREATE DATABASE dukaops_db;
```

Flyway creates and updates application tables when the backend starts. Hibernate validates the resulting schema.

### 3. Configure and start the backend

In a PowerShell terminal, set your actual database credentials:

```powershell
$env:POSTGRES_DB = 'dukaops_db'
$env:POSTGRES_USER = 'postgres'
$env:POSTGRES_PASSWORD = '<your-postgresql-password>'
cd dukaops-backend
.\mvnw.cmd spring-boot:run
```

The backend listens at `http://localhost:8000`. Its health endpoint is `http://localhost:8000/actuator/health`.

Environment variables above apply to the current terminal session. Override the development password fallback in `application.properties`; do not use it for a deployed environment.

**Windows PostgreSQL and WSL:** `localhost:5432` in WSL can reach a different database, such as the Compose container. A `postgres` account that works in Windows may not exist in that separate database. Docker's `host.docker.internal` address working inside a container also does not guarantee that the same address is reachable directly from WSL. If that route times out, run Maven from Windows PowerShell with a Windows JDK 21 and the Windows database settings shown above.

Maven does not automatically load the root `.env` file. Set database variables in the terminal that starts Maven, and use the PostgreSQL account password rather than the WSL `sudo` password. For local development without SMTP, `$env:MANAGEMENT_HEALTH_MAIL_ENABLED = 'false'` disables the optional mail health check without changing database health checks.

### 4. Configure and start the frontend

In a second terminal:

```powershell
cd dukaops-frontend
npm ci
Copy-Item .env.example .env.local
npm run dev
```

Set the following in `.env.local`:

```dotenv
VITE_API_URL=http://localhost:8000/api
```

Open `http://localhost:5173`. The development server uses a strict port setting, so it fails if `5173` is occupied. Restart Vite after changing environment variables.

Vite also listens on your network interfaces, so a phone on the same network can open `http://<your-computer-IP>:5173`. Port `5173` is reserved for Vite; the Docker frontend uses `http://localhost:5174` to avoid overlapping listeners on Windows. Overlapping listeners can make `localhost` show an old Docker build while `127.0.0.1` or the computer's network IP shows the current source. If a Docker frontend was created with the old port mapping, stop it with `docker compose stop frontend`, then recreate it using the updated Compose configuration. For Docker development, run `docker compose up -d --build backend frontend` after source or configuration changes; this applies the new frontend port and backend CORS origins. Use a hard refresh after switching servers.

Register a business through the public registration page, then sign in. Registration passwords require 12–64 characters. `VITE_API_USERNAME` and `VITE_API_PASSWORD` are optional development fallbacks; normal use relies on sign-in. Never embed production credentials in Vite environment variables because they are exposed in the browser bundle.

## Configuration reference

### Password recovery by email

Login links to `/forgot-password`; reset links open `/reset-password`. Recovery requires a working SMTP account. Set these environment variables in the backend terminal before starting Spring Boot:

```powershell
$env:SMTP_HOST = '<your-smtp-host>'
$env:SMTP_PORT = '587'
$env:SMTP_USERNAME = '<your-smtp-username>'
$env:SMTP_PASSWORD = '<your-smtp-password>'
$env:MAIL_FROM = '<verified-sender-email>'
$env:FRONTEND_URL = 'http://localhost:5173'
```

`SMTP_AUTH` and `SMTP_STARTTLS` default to `true`. Use your provider's SMTP credentials and a verified sender. Never place them in frontend configuration. `FRONTEND_URL` must be the actual browser-facing address; use HTTPS when deployed.

Reset links expire after 30 minutes. Only token hashes are stored. Successful resets consume the token and invalidate links issued against the previous password. Requests for unknown accounts receive the same acknowledgement as recognized accounts. Requests for the same account are limited to one email per minute. Configure additional request-rate limits at your reverse proxy before public deployment. SMTP delivery must be verified with your own provider; it is not enabled merely by building the application.

| Variable | Purpose |
| --- | --- |
| `POSTGRES_DB` | PostgreSQL database name; defaults to `dukaops_db` |
| `POSTGRES_USER` | PostgreSQL login; defaults to `postgres` |
| `POSTGRES_PASSWORD` | Database password; set explicitly for your environment |
| `SPRING_DATASOURCE_URL` | Optional complete JDBC connection URL override |
| `CORS_ALLOWED_ORIGINS` | Allowed frontend origins; backend defaults include ports `5173` and `4173`, and Compose also includes Docker frontend port `5174` |
| `VITE_API_URL` | Browser-facing API base URL |

Business preferences default to currency `TZS`, timezone `Africa/Dar_es_Salaam`, and date format `dd/MM/yyyy`.

## Account and team workflow

Business registration creates an OWNER account. Authorized owners and administrators can create staff accounts from **Team & Users → Add user**, assign a permitted role, and select branch access. The new member can log in immediately using the email and initial password provided by the administrator.

Existing roles are OWNER, ADMIN, MANAGER, and STAFF. Backend services enforce role policies and use authenticated principal identities for tenant-scoped operations. Ordinary profile updates cannot change tenant identity or roles. Passwords are hashed with BCrypt.

| Permission | OWNER | ADMIN | MANAGER | STAFF |
| --- | --- | --- | --- | --- |
| Business operations across branches | Yes | Yes | Assigned branches | No |
| Create branches and manage catalogue | Yes | Yes | View catalogue; edit assigned branches | No |
| Receive/adjust stock and reorder levels | Yes | Yes | Assigned branches | No |
| View stock and complete sales | All tenant branches | All tenant branches | Assigned branches | Assigned branches |
| Manage users | Yes | Non-owner roles under existing privilege rules | No | No |
| Reports | Tenant-wide | Tenant-wide | Explicit assigned branch; no business-wide contact reports | No |
| Subscription/billing information | Yes, where available | No | No | No |
| Change own profile/password | Yes | Yes | Yes | Yes |

Product deletion remains owner-only and is blocked when stock or transaction history exists. Ownership changes are outside ordinary user-management endpoints. Administrators cannot demote, suspend or change branch access for another administrator. Tenant enumeration is disabled. React hides restricted navigation and editing controls, and each role receives an appropriate home page and settings sections; backend authorization remains authoritative. Manager reports and sales CSV downloads use the selected assigned branch and date range. No new roles or schema migrations are needed for this policy.

The API currently uses stateless HTTP Basic authentication. The frontend stores sign-in credentials in browser local storage. Review this credential-storage approach before production deployment and serve the application over HTTPS.

## API modules

| Base path | Purpose |
| --- | --- |
| `/api/auth` | Registration and authenticated account details |
| `/api/team/users` | Staff creation, roles, status, and branch assignments |
| `/api/team/invitations` | Existing invitation API retained for compatibility |
| `/api/products` | Product management |
| `/api/tenants/{tenantId}/branches` | Branch management |
| `/api/inventory` | Stock receipts, adjustments, and history |
| `/api/sales` | Checkout, order details, lists, and summaries |
| `/api/contacts/customers` | Customer contacts |
| `/api/contacts/suppliers` | Supplier contacts |
| `/api/reports` | Overview, sales, inventory, products, contacts, and CSV exports |
| `/api/settings` | Business, preferences, profile, password, notifications, subscription availability |

Except for registration and invitation acceptance, API requests require authentication. Reporting and Settings are still evolving; not all interface controls or requested analytics are implemented end to end. Confirm authorization and branch filtering for each reporting endpoint before exposing financial data in production.

## Tests and production builds

Run backend tests from `dukaops-backend` with an available PostgreSQL database and the appropriate environment variables:

```powershell
.\mvnw.cmd clean test
```

The integration tests load the Spring application, use PostgreSQL, and run Flyway. Prefer a dedicated test database rather than a production database. No successful backend test run is claimed by this README.

Build and preview the frontend from `dukaops-frontend`:

```powershell
npm run build
npm run preview
```

Build the backend JAR:

```powershell
.\mvnw.cmd clean package
```

## Database changes

Add a new versioned Flyway migration for each schema change. Never edit or delete a migration that has already been applied. Keep entity mappings consistent with migrations because `spring.jpa.hibernate.ddl-auto=validate` is enabled.

## Troubleshooting

**Invalid `JAVA_HOME`:** point it to a JDK directory containing `bin/java.exe`, reopen the terminal, and verify `java -version`.

**Frontend cannot connect:** confirm PostgreSQL and Spring Boot started successfully, verify `VITE_API_URL`, and inspect the failing request in browser developer tools. A successful frontend build does not confirm that the API is running.

**Port `5173` is occupied:** stop the previous development server or configure a different port and update the backend's allowed CORS origins.

**Database authentication fails:** use the password for the configured PostgreSQL role. pgAdmin's own master password is not the database role password.

**A fixed query still fails:** stop the backend and rebuild so the running classes match the source:

```powershell
.\mvnw.cmd clean spring-boot:run
```

**Docker still runs an old backend:** restarting a container reuses its existing JAR. Rebuild and recreate the backend to include source fixes, including the sales search fix for PostgreSQL `lower(bytea)` errors. If you use the PostgreSQL instance installed on Windows, run this from the repository root:

```powershell
docker compose -f docker-compose.yml -f docker-compose.windows-db.yml up -d --no-deps --build backend
```

The override connects the backend to Windows PostgreSQL through `host.docker.internal` and keeps the API on port `8001`. Set `POSTGRES_DB`, `POSTGRES_USER` and `POSTGRES_PASSWORD` to that database's configuration. A backend previously started with `docker compose run --service-ports` must be stopped first to free port `8001`. For the separate database managed by Compose, use `docker compose up -d --build backend` without the Windows override.

The Windows override disables the optional SMTP health check by default, so an unconfigured mail provider does not mark the local application unhealthy. Set `MAIL_HEALTH_ENABLED=true` after configuring SMTP to include mail availability in the health result.

**Migration or schema validation fails:** inspect the startup error and applied migration history before changing anything. Preserve existing data and use additive migrations.


