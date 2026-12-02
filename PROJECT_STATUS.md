# AgriLedger project status

Updated 2 December 2026 · Local development workspace

## What AgriLedger is

AgriLedger is a farm workforce and wage ledger for a team of about 10–15 workers. It replaces notebook tracking of hours, work categories, hourly rates, irregular wage payments and outstanding balances. An employee can do several tasks in one day at different rates. The owner can pay part of what the employee has earned, record an explicitly approved advance, and carry the balance across months and years.

The owner manages workers, rates, payments, reports, audit history and accounts. Supervisors record attendance and work sessions. The app records payments made in cash, by UPI or by bank transfer. There is no payment processing integration.

## What is built

The plantation expansion adds farm finances, inventory and production workflows, payroll approvals, equipment and an authenticated statement generator. See the [plantation workflow guide](docs/PLANTATION_WORKFLOWS.md) and the [implementation checklist](IMPLEMENTATION_CHECKLIST.md) for the new scope and remaining requirements.

| Area | Implemented |
| --- | --- |
| Accounts | One-hour JWT access sessions, BCrypt, logout with server-side revocation, login throttling, owner-managed password reset and farm-scoped permissions |
| Employees | Create and edit profiles, generated employee codes, active and inactive status, search, individual work summaries and statements |
| Tasks and rates | Custom agricultural tasks, Kannada task names, dated worker defaults and task defaults, worker-task rates, and owner-approved session overrides with reasons |
| Attendance | Multiple sessions per worker per day, manual and bulk entry, live clock-in and clock-out, break tracking, overlap checks, daily/weekly/monthly views, attendance statuses and corrections |
| Wages and payments | Integer minutes, Java `BigDecimal` calculations, stored rate snapshots, partial/full payments, confirmed advances, receipts, idempotency and authorized reversals |
| Ledger | Append-only credits and debits, dated opening balances and adjustments, deterministic running balances and traceable corrections |
| Reports | Farm overview, attendance, wage, payment, task-cost and outstanding-balance reports, CSV statements and browser printing for reports and receipts |
| Analytics | Authenticated Flask service for workforce, payment and expense trends and flags for payment review. Spring Boot remains authoritative for financial records |
| Interface | Responsive React workspace, owner and supervisor navigation, English and Kannada key workflows, mobile attendance and light/dark themes |
| Offline attendance | Installable app shell, local manual drafts scoped to the signed-in account, reconnect sync, conflict display and UUID deduplication |
| Delivery | Docker Compose, PostgreSQL migrations, Windows PowerShell scripts, GitHub Actions definition, Swagger/OpenAPI, Postman collection and 15 fictional demo workers |

## How it works

- **Frontend.** React and TypeScript render the workspace. Vite and Tailwind handle the build and styles. The app uses React Router, TanStack Query, React Hook Form, Zod, Recharts and i18next.
- **Backend.** Java 21 and Spring Boot serve the API under `/api/v1`. Spring Security validates access, Hibernate and Spring Data JPA acquire the worker lock, and parameterized SQL handles statements and reports.
- **Database.** PostgreSQL 17 persists data. Flyway applies the schema changes. Farm IDs come from the authenticated account. Database constraints link records within the same farm.
- **Analytics.** Python 3.13, Flask, Pandas and NumPy process authenticated snapshots from Java. Flask has no direct access to PostgreSQL.
- **Deployment.** Nginx serves the production frontend in Compose. The Java API, Flask service and PostgreSQL run in separate containers. A persistent volume holds the PostgreSQL database.

### Rules that protect the balance

1. The rate order is employee-task rate → task default → employee default, all by work date. An owner override requires a reason.
2. The backend subtracts unpaid breaks from the session minutes, then multiplies by the hourly rate and divides by 60. It rounds the final session amount to two decimals using `HALF_UP`.
3. Finalized sessions keep their original rate. A correction posts the difference with a reason. Open sessions earn wages only when closed.
4. Attendance and financial writes lock the worker and commit the source record, ledger entry and audit entry together. UUIDs make retries safe for completed sessions, payments and adjustments.
5. An advance needs explicit approval of its maximum amount. The server recalculates availability under lock and rejects an unapproved excess.
6. A ledger entry keeps its original value. A reversal or adjustment adds a new entry. The employee's current balance includes all financial dates. Statements calculate running balances in date and entry-ID order.

**Example.** Ramesh earns ₹240 for 3 hours of irrigation at ₹80/hour, ₹600 for 5 hours of harvesting at ₹120/hour, and ₹360 for 6 hours of maintenance at ₹60/hour. After a ₹500 cash payment and a ₹200 UPI payment, ₹500 remains. Two new harvesting hours at the updated rate of ₹150 add ₹300, producing a balance of **₹800**. The earlier harvesting entry remains ₹600 and retrying the UPI request leaves one debit.

## Start it locally

On Windows, start Docker Desktop. From the project root:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\setup.ps1
docker compose up --build
```

Open the [local workspace](http://127.0.0.1:5173) and use `owner` or `supervisor`. Check the local `.env` for the respective `OWNER_PASSWORD` and `SUPERVISOR_PASSWORD` values. Keep these values private. The development [Swagger UI](http://127.0.0.1:8080/swagger-ui.html) documents the API. See the [development guide](docs/DEVELOPMENT.md) for native startup, configurable ports and a synthetic seed command.

Before adding real worker records, set up a separate empty database and new credentials. The demo fixtures are synthetic. The setup script leaves an existing `.env` in place and startup preserves the PostgreSQL volume.

## Verification status

| Check | Observed result |
| --- | --- |
| Java wage rules and PostgreSQL integration | 7 tests passed against a native PostgreSQL 17.12 test database. The suite also passed with Testcontainers |
| Ramesh finance scenario | Passed with ₹1,200 initial earnings, ₹500 after two payments and ₹800 after the new rate. Duplicate submission, one wage credit per session and ledger reconciliation covered |
| Concurrency and roles | Passed competing payments, approved advance, authorization, reversal, rollback and farm isolation checks |
| Python and Flask | 7 tests passed. The native Java API successfully retrieved a 30-day Flask summary |
| Frontend | 2 Vitest tests passed and the production build compiled. npm reported zero advisories at the time of the check |
| Browser journeys | Three Playwright tests passed against Compose. They covered the owner workflow, mobile supervisor navigation with Kannada, and offline drafts, conflicts and a cached reload |
| Docker | All four services became healthy. Reapplying the 15-worker synthetic seed performed no new inserts |
| Persistence | Restarting the complete Compose stack preserved Ramesh’s ₹800 balance and all six ledger entries |
| Synthetic performance sample | With 16 fictional workers, 30 sequential requests per endpoint measured 12.8 ms median for dashboard and 11.6 ms median for the six-entry ledger |

The local Git repository contains the implementation and documentation milestones. The CI workflow is included for GitHub to run when the project is published.

[Desktop dashboard screenshot](docs/screenshots/dashboard.png) · [Mobile attendance screenshot](docs/screenshots/mobile-attendance.png)

## What remains

### Before using real records

- Verify the final build on the target device and rehearse backup and restore using an isolated database. Configure HTTPS, a private database network, managed secrets and rate limits for any network deployment.
- Reconcile opening balances against the notebooks and assign separate credentials to everyone who has access. Document the farm's payment and advance process.
- Recheck the Kannada labels with the people who will use the app. The principal workflows are translated, and some administrative copy and server errors use English fallback.

### Future development

- Add employee photo uploads, explicit task eligibility, more configurable wage rules and overtime, and support for shifts spanning midnight.
- Add employee self-service, flexible roles and multi-farm administration. The current interface provisions one farm and uses fixed owner/supervisor roles.
- Add richer notifications, forecasting once there is enough real data, and richer reporting and export options.
- Expand offline functionality with editable conflict resolution and additional device coverage. Drafts are local to a browser, and users need to sign in online after a reload. Payments require an online connection.
- Add longer-running load and recovery exercises before larger deployments. Use synthetic benchmarks as a local baseline.

## Where to find details

| File | Contents |
| --- | --- |
| [README.md](README.md) | Project overview, quick start and stack |
| [TASKS.md](TASKS.md) | Milestone checklist and backlog |
| [AGENTS.md](AGENTS.md) | Repository and financial integrity conventions |
| [Architecture](docs/ARCHITECTURE.md) and [database](docs/DATABASE.md) | Service flow, PostgreSQL tables and diagrams |
| [Business rules](docs/BUSINESS_RULES.md) and [API](docs/API.md) | Wage, payment and ledger behavior, plus routes and request rules |
| [User guide](docs/USER_GUIDE.md) | Day-to-day farm workflows |
| [Development](docs/DEVELOPMENT.md), [deployment](docs/DEPLOYMENT.md) and [testing](docs/TESTING.md) | Setup, environment, backup, recovery and actual verification |
| [Postman collection](docs/AgriLedger.postman_collection.json) | Runnable local example requests for the Ramesh scenario |
| [Interview guide](INTERVIEW_GUIDE.md) | Technical decisions and interview questions |
