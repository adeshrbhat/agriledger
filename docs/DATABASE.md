# PostgreSQL schema

Migrations V5–V10 add plantations and blocks, contacts, the chart of accounts, journal headers and lines, stock warehouses/items/operations/moves, statement snapshots, work assignments, payroll selections, operational registers and receipt attachments. Each nonzero worker ledger entry has one balanced journal identified by its source key. Stock balances are derived from signed movements. Statement snapshots are scoped to the requesting farm and user.

Flyway is the migration source of truth. All workforce and financial queries take the farm ID from the signed-in account. Composite foreign keys protect cross-farm references in addition to application filters. A farm can have many employees and users. The MVP bootstraps one farm and up to two fixed-role accounts.

```mermaid
erDiagram
    FARMS ||--o{ USERS : has
    USERS ||--o{ ACCESS_SESSIONS : holds
    FARMS ||--o{ EMPLOYEES : hires
    FARMS ||--o{ TASKS : defines
    EMPLOYEES |o--o{ WAGE_RATE_HISTORY : receives
    TASKS |o--o{ WAGE_RATE_HISTORY : prices
    EMPLOYEES ||--o{ ATTENDANCE_RECORDS : marks
    EMPLOYEES ||--o{ WORK_SESSIONS : works
    TASKS ||--o{ WORK_SESSIONS : classifies
    EMPLOYEES ||--o{ PAYMENTS : receives
    EMPLOYEES ||--o{ LEDGER_ENTRIES : owns
    WORK_SESSIONS |o--o{ LEDGER_ENTRIES : sources
    PAYMENTS |o--o{ LEDGER_ENTRIES : sources
    USERS ||--o{ AUDIT_LOGS : acts
```

- `wage_rate_history` holds task defaults, employee defaults and employee-task overrides. Its nullable employee and task columns identify the scope. A unique key covers scope and effective date.
- `ledger_entries` stores wages, corrections, payments, reversals, opening balances and standalone adjustments. PostgreSQL rejects updates, deletes and truncation of the ledger through its append-only trigger. A unique partial index enforces one original wage credit per session. The employee statement index covers farm, employee, date and entry ID.
- `work_sessions` stores dates, farm-local times, integer minutes and the rate snapshot. One open session per worker is enforced by a partial unique index.
- `payments` binds one UUID idempotency key to a request within the farm. The approved advance portion is stored alongside amount, method and payment type.
- `audit_logs` stores committed changes with actor, record ID, timestamp, reason and snapshots where applicable. Passwords and tokens are excluded.
- INR and the default timezone are stored on the farm. Roles live on accounts. Wage entries live in the ledger. Notifications and refresh-token tables are deferred with those features.
