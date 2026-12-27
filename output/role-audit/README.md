# DukaOps role access and workspace review

The app now presents the actions each role can use, with matching backend enforcement. Restricted links, editing controls and business settings are hidden rather than leaving empty navigation groups or inaccessible forms.

## Role behavior

| Role | Available work | Restrictions |
| --- | --- | --- |
| Owner | Business-wide branches, catalogue, inventory, sales, contacts, team management, reports and available subscription information | Owner accounts stay protected in ordinary team-management endpoints; products with stock/history cannot be deleted |
| Admin | Business-wide operations, catalogue, branches, contacts, reports, and Manager/Staff accounts | Cannot manage Owner/Admin accounts, assign Admin/Owner roles, delete products or access billing |
| Manager | Dashboard, read-only catalogue, assigned branches, stock receipts/adjustments/reorder levels, sales and assigned-branch reports | No team/contact administration, catalogue editing, business settings or billing |
| Staff | Assigned-branch stock visibility, sales, personal profile/password and help | No direct inventory editing, catalogue administration, stock history, reports, team/contact administration or billing |

Every role keeps access to its own profile and password settings. Existing users' roles and branch assignments were preserved.

## Changes

- Staff signs in directly to Inventory. Other roles use Dashboard. Explicit route permissions reject unknown roles and restricted nested routes.
- Navigation groups are filtered before rendering, with practical Workspace, Operations, Business and Account labels. Empty groups and old MVP/SOON labels are removed.
- The header shows the actual business, signed-in person and branch scope, replacing a hardcoded branch, inactive search box and notification indicator.
- Staff inventory uses the full content width and stock-visibility metrics. Management quick actions, movement activity and irrelevant valuation placeholders are hidden.
- Manager catalogue pages hide editing controls, selection checkboxes and the restricted customer metric. Owner-only deletion remains visible only to Owners.
- Personal settings open by default for Manager/Staff. Business settings, customer SMS and subscription sections are role-filtered, including direct section queries.
- Admin peer-account changes are rejected in every team mutation: full updates, role changes, status changes and branch reassignment. UI controls follow the same rule.
- New Manager/Staff accounts created through the team form require a branch selection. Admin accounts are correctly labelled as having all-branch access.
- Manager reports and exports use the same assigned branch and actual date parameters. CSV is decoded as text, download errors are shown, and exports are offered only for supported sales data.
- Unimplemented product view/export actions, movement exports/filter buttons, branch filter buttons and sales date controls are removed. Report placeholders and misleading comparison labels are replaced with available data.
- Multi-branch dashboard rows use distinct keys. Mobile navigation has explicit open/close states and hides the desktop collapse control.
- Landing/login/register screenshots are refreshed from the actual components using demonstration data. The existing navy/teal palette, branding, screenshot sizes, animations and phone visibility rules are preserved.

## Verification

- **85 backend tests passed**, including 11 capability integration tests covering positive and negative role workflows. Tests ran against a separately created PostgreSQL database, not the application's business database.
- **15 frontend tests passed**, covering route/settings permissions, protected team members, report date/branch selection, authenticated CSV downloads and error handling.
- Production frontend build passed.
- Browser review covered Owner/Admin team controls and billing visibility; Manager read-only products, assigned-branch receipt forms and reports; Staff read-only inventory and personal settings.
- Desktop layouts and 390px/320px phone layouts showed no page-level horizontal overflow in the reviewed screens. Mobile navigation opens and closes correctly. Final browser checks reported no warnings or errors.
- Read-only checks with the existing Staff account confirmed one assigned branch; sales summary and personal profile returned HTTP 200; team, reports, contacts and billing returned HTTP 403.
- The stopped native development API was started on port 8000 with the saved Windows PostgreSQL configuration for the live checks.

Subscription/billing is still informational where the underlying feature is unavailable. Email/SMS delivery and refunds were not enabled by this work. Browser review images use demonstration data; real customer information is not embedded in public screenshots.

## Review images

- [Staff inventory — desktop](staff-inventory-desktop.jpg)
- [Staff inventory — phone](staff-inventory-mobile.jpg)
- [Admin team management](admin-team-desktop.jpg)
- [Manager branch reports](manager-reports-desktop.jpg)

The complete implementation and asset list is in [CHANGED_FILES.md](CHANGED_FILES.md).
