# AgriLedger — Project Handoff

> **Baseline:** `HEAD` `fddd78e` (`main`) · **Pre-plantation tag:** `agriledger-before-plantation-expansion` (`1c47a6c`)  
> **Scope:** Complete handoff covering both the core workforce/wage ledger (`V1`–`V4`) and the plantation finance, inventory, operations, and statement expansion (`V5`–`V10`).

---

## 1. What AgriLedger Is

AgriLedger replaces paper notebooks for small-to-medium farm teams (~10–15 workers) and plantation estates. It combines:

1. **Workforce & Wage Ledger (`V1`–`V4`):** Employees, custom agricultural tasks (English + Kannada), dated wage rates, multi-session daily attendance, live clock-in/clock-out, break deductions, partial/full payments, explicitly approved advances, append-only worker ledger, and offline attendance drafting.
2. **Plantation Finance, Inventory & Reporting (`V5`–`V10`):** Double-entry farm accounting, cash/bank balances, buyer/supplier credit invoices and settlements, budgets, loans, plantations/blocks, warehouses & weighted-average stock movements, work assignments, payroll approvals, equipment & field registers, journal receipt attachments, and snapshot-backed multi-format statements (`PDF`, `XLSX`, `DOCX`, `CSV`, `HTML`, `ZIP`).

There is **no payment-gateway integration**; payments record real-world Cash, UPI, Bank Transfer, Cheque, or Card settlements.

---

## 2. Architecture & Tech Stack

```
Browser (React 19 + Vite + Tailwind 4 + TanStack Query + IndexedDB + SW)
   │  Same-origin REST + Bearer JWT (Nginx in Compose / Vite proxy in dev)
   ▼
Spring Boot 4.0.10 / Java 21 (/api/v1)  ──▶  PostgreSQL 17 (Flyway V1–V10)
   │  X-Analytics-Key (internal HTTP)
   ▼
Python 3.13 / Flask 3.1.3 (Pandas, NumPy, ReportLab, OpenPyXL, python-docx)
```

| Layer | Technology | Role |
| --- | --- | --- |
| Frontend (`frontend/`) | React 19, TypeScript 5.9, Vite 7, Tailwind 4, TanStack Query 5, React Router 7, React Hook Form + Zod, Recharts, i18next (`en`/`kn`) | Responsive desktop/mobile UI, offline attendance queue (`IndexedDB`), service worker static shell cache (`public/sw.js`) |
| Backend (`backend/`) | Java 21, Spring Boot 4.0.10, Spring Security OAuth2 Resource Server (HMAC-SHA256 JWT), Spring Data JPA + `JdbcTemplate`, Hibernate (`ddl-auto: validate`), Flyway, Springdoc OpenAPI 3.0.3 | **Authoritative source** for all business rules, locking, transactions, ledger/journal postings, and authorization |
| Analytics & Exports (`analytics-service/`) | Python 3.13, Flask 3.1.3, Pandas, NumPy, ReportLab, OpenPyXL, python-docx, Waitress / Gunicorn | Stateless aggregate metrics, anomaly flags, and binary document rendering. **No DB access** |
| Database | PostgreSQL 17 (`postgres:17.12-alpine`) | Persistent relational store with composite farm FKs and immutability/balance triggers |
| Delivery | Docker Compose, Nginx (`frontend/nginx.conf`), PowerShell scripts (`scripts/`), GitHub Actions (`.github/workflows/ci.yml`) | Local orchestration, native dev startup, CI verification |

---

## 3. Repository & Code Map

### Backend (`backend/src/main/java/com/agriledger/`)
- **Security & Auth:** `security/SecurityConfig.java`, `security/Actor.java`, `auth/Auth.java`, `config/OpenApi.java`, `farm/FarmClock.java`, `audit/Audit.java`, `common/{ApiErrors,Database,DomainError}.java`
- **Workforce & Wage Ledger:** `employee/{Catalog,Employee,EmployeeRepository}.java`, `attendance/Attendance.java`, `wage/Wages.java`, `payment/Payments.java`, `ledger/Ledger.java`, `report/Reports.java`, `analytics/AnalyticsApi.java`
- **Plantation Expansion (`business/`):** `BusinessOverview.java`, `Finance.java`, `Inventory.java`, `Plantations.java`, `WorkPlanning.java`, `Operations.java`, `LabourPosting.java`, `JournalAttachments.java`, `Statements.java`

### Database Migrations (`backend/src/main/resources/db/migration/`)
| Migration | Contents |
| --- | --- |
| `V1__core.sql` | `farms`, `users`, `access_sessions`, `employees`, `tasks`, `wage_rate_history`, `work_sessions`, `attendance_records`, `payments`, `ledger_entries`, `audit_logs` |
| `V2__reserve_bootstrap_farm_id.sql` | Reserves bootstrap farm ID `1` |
| `V3__payment_type_and_adjustment_idempotency.sql` | `payments.payment_type`, `ledger_entries.request_key` / `request_hash` idempotency |
| `V4__entry_corrections.sql` | `attendance_records.manually_set`, `payments.corrects_payment_id` self-FK |
| `V5__plantation_finance_inventory.sql` | `plantations`, `plantation_blocks`, `business_contacts`, `business_accounts`, `business_journals`, `business_lines`, `business_budgets`, `stock_warehouses`, `stock_items`, `stock_operations`, `stock_moves` |
| `V6__statement_snapshots.sql` | `statement_snapshots` |
| `V7__labour_accounting.sql` | Links `business_journals.employee_id` and `payments.business_account_id` |
| `V8__work_planning_payroll.sql` | `work_sessions` (`plantation_id`, `block_id`), `work_assignments`, `payroll_runs`, `payroll_items` |
| `V9__operations_registers.sql` | `plantation_assets`, `asset_services`, `farm_observations` |
| `V10__financial_attachments.sql` | `journal_attachments` |

### Frontend (`frontend/src/`)
- **Shell & Offline:** `main.tsx`, `layouts/App.tsx`, `services/api.ts`, `services/attendanceDrafts.ts`, `hooks/{attendanceQueue.tsx,data.ts,online.ts}`, `locales/i18n.ts`, `utils/{format.ts,periods.ts}`, `components/{ui,business}.tsx`
- **17 Pages (`pages/`):**
  - Shared (`OWNER` + `SUPERVISOR`): `Dashboard` (`/`), `Employees` (`/employees`), `Profile` (`/employees/:id`), `Attendance` (`/attendance`), `WorkPlanning` (`/work-planning`), `Reports` (`/reports`), `Settings` (`/settings`)
  - Owner-only (`OWNER`): `Reminders` (`/reminders`), `Finance` (`/finance`), `Tasks` (`/tasks`), `Payments` (`/payments`), `Ledger` (`/ledger`), `Inventory` (`/inventory`), `Plantations` (`/plantations`), `Statements` (`/statements`), `Audit` (`/audit`)

### Analytics & Export Worker (`analytics-service/`)
- `app/__init__.py` — `/health`, `/analytics/{summary,attendance,expenses,anomalies}`, `/exports/{pdf,xlsx,docx,csv,html,zip}`
- `services/metrics.py` — Workforce, expense trend, and anomaly summaries
- `services/exports.py` — Snapshot document formatting with formula/HTML escaping

---

## 4. Non-Negotiable Rules & Financial Invariants

Defined in [AGENTS.md](AGENTS.md), [docs/BUSINESS_RULES.md](docs/BUSINESS_RULES.md), and [SECURITY_CHECKLIST.md](SECURITY_CHECKLIST.md):

1. **Farm Isolation:** Every query derives `farm_id` from the authenticated JWT (`Actor.from(jwt)`), reinforced by composite foreign keys on `(farm_id, ...)` in PostgreSQL.
2. **Auth & Session Model:** Passwords use BCrypt (cost 12); login enforces DB account lockout and an in-process IP throttle. 1-hour HMAC-SHA256 JWTs (`iss: "agriledger"`) are verified per request against `access_sessions` + active `users` row (`logout` and password resets revoke sessions server-side). The frontend stores the JWT in memory only (browser reload requires signing in again).
3. **Wage Math (`Wages.java`):** Whole-minute timestamps only; `paidMinutes = end - start - unpaidBreak > 0`; `earned = rate * minutes / 60` rounded to 2 decimal places with `RoundingMode.HALF_UP`. Open clock-in sessions earn nothing until clocked out.
4. **Rate Precedence:** Resolved by work date in order: `employee-task rate` → `task default` → `employee default`. Owner session overrides require a reason. Finalized sessions preserve their stored rate snapshot; corrections post delta entries.
5. **Locking & Idempotency:** Attendance, payment, and ledger writes lock the `employees` row (`FOR UPDATE`); finance/inventory/asset writes lock `farms` (`FOR UPDATE`). Payments require `Idempotency-Key` UUID header; sessions, adjustments, finance, inventory, and asset/service endpoints use `requestKey` UUIDs. Advances require explicit max-amount approval recalculated under lock.
6. **Immutability & Double-Entry:** `ledger_entries` is append-only (PostgreSQL trigger blocks `UPDATE`/`DELETE`/`TRUNCATE`). `business_journals` rejects unbalanced debits/credits via a deferred PostgreSQL trigger. Corrections append counter-entries; stock- or wage-linked journals must be corrected from their source workflow.
7. **Inventory Valuation:** Weighted-average cost per `(item, warehouse)`. Supports `OPENING`, `PURCHASE`, `CONSUME`, `TRANSFER`, `HARVEST`, `PROCESS`, `SALE`, `LOSS`. Reversing a stock operation requires reversing later active moves at affected positions first.
8. **Statement Snapshots & Export Safety:** `POST /api/v1/business/statements/preview` freezes a snapshot scoped to `(farm_id, owner_user_id)` with 45-minute expiry (`preview` shows up to 50 rows/section; exports allow up to 10,000 rows across 27 modules). Downloads serve `Cache-Control: no-store`, sanitize CSV formula prefixes, write explicit string cells in XLSX, escape HTML/PDF text, and enforce 5 MB max + signature checks on journal attachments.

---

## 5. API Surface Summary

Base path `/api/v1` (full reference in [docs/API.md](docs/API.md), Swagger UI at `/swagger-ui.html` when `SPRING_PROFILES_ACTIVE=dev`; disabled in `prod`):

- **Auth & Farm:** `/auth/{login,logout,users,users/{id}/password}`, `/settings`, `/audit-logs`
- **Workforce & Payroll Ledger:** `/employees/**`, `/tasks/**`, `/attendance/**`, `/work-sessions/**`, `/payments/**`, `/employees/{id}/{balance,ledger,ledger/adjustments}`
- **Dashboard, Reports & Analytics:** `/dashboard/{summary,attendance,expenses}`, `/reports/**`, `/analytics/{summary,expense-trends,anomalies}`
- **Plantation Business (`/business`):** `/overview`, `/overview/reminders`, `/accounts`, `/transactions`, `/transactions/{id}/reverse`, `/transactions/{id}/attachments`, `/invoices`, `/budgets`, `/plantations`, `/blocks`, `/contacts`, `/inventory/{items,warehouses,balances,operations,operations/{id}/reverse}`, `/assignments`, `/payroll/{preview,approve}`, `/assets`, `/assets/services`, `/observations`, `/statements/{preview,{reference}/{format}}`

---

## 6. Local Setup, Ports & Operations

1. **Generate `.env`:**
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\setup.ps1
   ```
   Populates `DB_PASSWORD`, `JWT_SECRET`, `ANALYTICS_KEY`, `OWNER_PASSWORD`, and `SUPERVISOR_PASSWORD` in `.env` (existing `.env` is preserved). Pass `-Native` to also install `frontend` npm packages and `analytics-service/.venv`.
2. **Start Stack:**
   - Docker Compose: `docker compose up --build` (or `.\scripts\start.ps1 -Component Compose`)
   - Native dev: run `.\scripts\start.ps1 -Component Backend|Analytics|Frontend` in separate terminals.
3. **Default Ports:** Frontend `5173` · Backend `8080` · Analytics `5000` · PostgreSQL `5432` (all Compose ports bind to `127.0.0.1`).
4. **Demo Seed (15 fictional workers + 3 Kannada tasks, idempotent):** See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) and [database/seed/demo.sql](database/seed/demo.sql).
5. **Production & Backups:** Run with `SPRING_PROFILES_ACTIVE=prod` behind HTTPS with explicit `CORS_ORIGINS`, private PostgreSQL/Flask network, and `pg_dump -Fc` / `pg_restore` runbook in [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md).

---

## 7. Testing & CI Baseline

- **Run suites locally:**
  ```powershell
  powershell -ExecutionPolicy Bypass -File .\scripts\test.ps1 -UseTestcontainers
  # Add -EndToEnd (with E2E_URL=http://127.0.0.1:5173) to run Playwright against a running stack
  ```
- **CI (`.github/workflows/ci.yml`):** Runs on `push` / `pull_request` — Java `mvnw -B -ntp verify` (against PostgreSQL 17.12), Python `pytest -q`, Frontend `npm test`, `npm run build`, `npm audit --audit-level=moderate`, Playwright E2E (`npm run e2e`), and `docker compose config --quiet`.
- **Last Recorded Verification ([docs/TESTING.md](docs/TESTING.md), [docs/PLANTATION_VALIDATION.md](docs/PLANTATION_VALIDATION.md)):**
  - Plantation release suite passed **12 JUnit tests**, **9 Pytest tests**, **2 Vitest tests**, and **4 Playwright tests** (Edge + Docker Compose), plus a smoke check across all 27 statement modules / 34 sections and a 1,500-row PDF/XLSX export check.
  - **Verification limits:** Tested on local Windows Docker Compose + Edge; formal Office/LibreOffice rendering checks, sustained load tests, and remote/hosted CI runs remain open.

---

## 8. Open Backlog & Risks

Consolidated from [TASKS.md](TASKS.md), [IMPLEMENTATION_CHECKLIST.md](IMPLEMENTATION_CHECKLIST.md), [PROJECT_STATUS.md](PROJECT_STATUS.md), and [SECURITY_CHECKLIST.md](SECURITY_CHECKLIST.md):

- **Operations & Security:** Run hosted CI on GitHub; rehearse real-device backup/restore; add custom roles/plantation-scoped membership, MFA, attachment malware scanning, object storage, scheduled automated backups, and scheduled cleanup of expired `statement_snapshots`.
- **Finance & Labour:** Draft/approval journals, recurring expenses, bank reconciliation/import, accounting period closes, loan schedules, multi-owner capital/distribution workflows; salaried/daily/overtime/piece/overnight/contractor wage rules, advance recovery plans, employee self-service payslips, worker photos & task eligibility.
- **Inventory, Operations & Reporting:** Purchase orders/quotations/partial receipts, batch FIFO/FEFO & expiry quarantine, unit conversions, sales tax details, equipment disposal/posted depreciation, verified external weather/AGMARKNET feeds, async exports above the 10,000-row snapshot cap, audit log UI, full Kannada translation of admin/server errors and exports, and offline queues for finance/harvest/stock.

---

## 9. Further Reading

- Conventions & financial guardrails: [AGENTS.md](AGENTS.md)
- Architecture, DB & API reference: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/DATABASE.md](docs/DATABASE.md), [docs/API.md](docs/API.md), [docs/BUSINESS_RULES.md](docs/BUSINESS_RULES.md)
- Workflows & guides: [docs/USER_GUIDE.md](docs/USER_GUIDE.md), [docs/PLANTATION_WORKFLOWS.md](docs/PLANTATION_WORKFLOWS.md), [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md), [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md)
- Checklists & verification: [PROJECT_STATUS.md](PROJECT_STATUS.md), [FEATURE_REQUIREMENTS.md](FEATURE_REQUIREMENTS.md), [IMPLEMENTATION_CHECKLIST.md](IMPLEMENTATION_CHECKLIST.md), [SECURITY_CHECKLIST.md](SECURITY_CHECKLIST.md), [TASKS.md](TASKS.md), [docs/TESTING.md](docs/TESTING.md), [docs/PLANTATION_VALIDATION.md](docs/PLANTATION_VALIDATION.md), [INTERVIEW_GUIDE.md](INTERVIEW_GUIDE.md)
