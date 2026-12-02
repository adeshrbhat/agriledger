# REST API

Base path `/api/v1`. Development Swagger UI and OpenAPI JSON live at `/swagger-ui.html` and `/v3/api-docs`. Use ISO dates (`YYYY-MM-DD`), farm-local times (`HH:mm`), and money as decimal strings in writes or JSON decimal numbers with at most two fractional digits. Responses use JSON. Validation and conflicting-state errors use a problem detail with a human-readable message. Invalid or expired access tokens return 401.

| Resource | Operations |
| --- | --- |
| `/auth/login`, `/auth/logout` | Create or revoke a one-hour access session |
| `/auth/users`, `/auth/users/{id}/password` | Owner account list and administrator reset |
| `/employees`, `/employees/{id}`, `/employees/{id}/status` | Search, pagination, create, edit and status |
| `/tasks`, `/tasks/{id}` | List, create, edit and disable tasks |
| `/employees/{id}/wage-rates`, `/tasks/{id}/wage-rates` | Read and schedule effective rates |
| `/attendance`, `/attendance/bulk`, `/attendance/status` | List daily states, record sessions and update status |
| `/work-sessions`, `/work-sessions/quote` | List, record or quote a session |
| `/work-sessions/clock-in`, `/work-sessions/{id}/clock-out`, `/work-sessions/{id}/corrections` | Live work and corrections |
| `/payments`, `/payments/{id}`, `/payments/{id}/reverse`, `/payments/{id}/correction-preview`, `/payments/{id}/corrections` | Record, retrieve, reverse and replace a corrected payment |
| `/employees/{id}/balance`, `/employees/{id}/ledger`, `/employees/{id}/ledger/adjustments` | Balance, statement and explicit corrections |
| `/dashboard/summary`, `/dashboard/attendance`, `/dashboard/expenses` | Farm dashboard and trends |
| `/reports/{report}`, `/reports/employee/{id}`, `/reports/employee/{id}/statement` | Reports, worker totals and CSV statements |
| `/analytics/summary`, `/analytics/expense-trends`, `/analytics/anomalies` | Authenticated read-only Flask reports through Java |
| `/audit-logs`, `/settings` | Owner audit and farm settings |
| `/business/overview`, `/business/overview/reminders` | Period finance metrics and data-derived alerts |
| `/business/accounts`, `/business/transactions`, `/business/invoices`, `/business/budgets` | Finance accounts, journals, partial settlements and budgets |
| `/business/transactions/{id}/attachments` | Owner-only receipt listing, upload and download |
| `/business/plantations`, `/business/blocks`, `/business/contacts` | Plantations, blocks, buyers and suppliers |
| `/business/inventory/{items,warehouses,balances,operations}` | Inventory master data, balances, movement history and linked operations |
| `/business/assignments`, `/business/payroll/{preview,approve}` | Work assignments, payroll preview and approval |
| `/business/assets`, `/business/assets/services`, `/business/observations` | Equipment, servicing and manual field records |
| `/business/statements/preview`, `/business/statements/{reference}/{format}` | Generate scoped snapshots and export PDF, XLSX, DOCX, CSV, HTML or ZIP |

Send `Authorization: Bearer <accessToken>` after login. Swagger has an **Authorize** button. Use a UUID header `Idempotency-Key` for each payment and reuse it on a retry. Send a UUID `requestKey` in session and ledger-adjustment bodies. Use a new UUID for each intended new transaction.

Pagination is zero-based with `page` and `size`. Size limits are 100. Endpoints that accept `from` and `to` use inclusive dates. Reports include `attendance`, `wages`, `payments`, `outstanding-balances`, `task-costs` and `expenses`. Add `format=csv` to export.
