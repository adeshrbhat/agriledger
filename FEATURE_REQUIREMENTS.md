# Plantation expansion requirements and gap analysis

The pre-change checkpoint is `agriledger-before-plantation-expansion` at `1c47a6c`. This expansion keeps the React UI, Spring Boot API, PostgreSQL, and Python analytics. The worker ledger, attendance drafts, correction history and the two local farm workspaces already in PostgreSQL are part of the baseline.

| Brief area | Existing baseline | Expansion work |
| --- | --- | --- |
| Finance | Worker wages, payments, advances and an append-only worker ledger | Farm-level double entry, cash and bank, income and expenses, party invoices, partial collections and settlements, transfers, budgets, loans and accounting reports |
| Labour | Profiles, dated rates, hourly attendance, payroll payable balances, partial settlement, archived workers and offline attendance | Allocation, payroll approvals and account-backed settlement, compensation models and contractors |
| Inventory | No stock model | Item and warehouse catalogues, purchases, usage, transfers, valuations, stock integrity and statements |
| Plantation operations | Farm workspace only | Plantations, blocks, harvest, processing, crop sales and operational registers |
| Statements | Worker CSV, date-filtered reports and browser print | Dedicated date presets, running balances, report sections, authenticated PDF, XLSX, DOCX, CSV and ZIP |
| Security and operations | Scoped owner/supervisor security, audit, Docker, and backup runbook | New scoped endpoints, repeat-safe postings, export audit, backup validation, then broader roles and import/export |
| Advanced | Basic analytics, English/Kannada, attendance offline queue | Offline posting queues, notifications, external weather and prices, OCR, forecasting and assisted data entry |

## Delivery order

1. Keep migrations additive and fulfil journal and stock invariants before exposing forms.
2. Add usable finance, inventory and plantation workflows. Preserve hourly attendance, payroll history and cash settlement behavior.
3. Build one authorized statement dataset for preview and exports. Share date filters across modules.
4. Run isolated service, database and browser tests. Validate a backup before upgrading the live local workspace.
5. Track the remaining brief items in [IMPLEMENTATION_CHECKLIST.md](IMPLEMENTATION_CHECKLIST.md).
