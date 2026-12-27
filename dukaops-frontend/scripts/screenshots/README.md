# Public product screenshots

The public previews are browser screenshots of the application's actual `DashboardPage`, `StockMovementsPage` and `InventoryPage`, rendered inside the real `AppShell` with the normal application styles and Stock Cube logo. They use demonstration data, labelled in the public preview captions.

The screenshot studio is development-only, has no production route, and is excluded from the normal Vite build. It seeds an isolated React Query cache, disables fetching, and never signs in, registers an account, or changes backend data.

To refresh screenshots after an interface change:

1. Start the frontend with `npm run dev`.
2. Open `/scripts/screenshots/index.html?screen=dashboard`, then use `screen=movements` and `screen=inventory`.
3. Capture the browser viewport at the top of each page. Current captures use a 1280 × 720 viewport. Save JPEGs to `public/screenshots/dashboard.jpg`, `stock-movements.jpg` and `inventory.jpg` respectively.
4. Check the public landing, login and registration pages at desktop, tablet and phone sizes. Screenshot sections are hidden below 768 pixels. On tablets the previews use the full available width, including below the authentication forms; on desktops authentication previews have a wider column.

The shared `src/components/public/AppScreenshot.jsx` displays each screenshot with a decorative animated activity strip and links to open the original image at full size. The image itself remains static and all activity-strip animation stops when the visitor requests reduced motion. Marketing pages load static assets and do not require an authenticated API session.

## Role workspace review

Add `role=OWNER`, `ADMIN`, `MANAGER` or `STAFF` to the studio URL. For example, `/scripts/screenshots/index.html?screen=inventory&role=STAFF`. Supported screens also include `products`, `branches`, `team`, `settings`, `reports` and `sales`. Use `section=profile` or `section=security` for personal settings. A role requesting a restricted screen is shown its permitted home screen instead.

The studio renders the actual app components with role-specific demonstration data and an isolated query cache. Use it to inspect layouts and open forms without submitting them. Submitting a form is not part of the screenshot workflow. Permission enforcement is verified separately by backend integration tests and frontend permission tests; the studio does not change real users or branch assignments.
