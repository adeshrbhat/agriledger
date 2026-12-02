# AgriLedger conventions

- Keep Spring Boot authoritative for attendance, wages, payments and balances.
- Bind every business query to the authenticated farm. Derive farm identity from the account.
- Use BigDecimal, PostgreSQL NUMERIC and integer minutes. Round each completed session to two decimals using HALF_UP.
- Write changes and their audit or ledger entries in the same transaction. Lock the employee before checking overlaps, balances or idempotency.
- Keep schema changes in new Flyway migrations. Use synthetic fixtures and environment-based secrets.
- Run the relevant checks before claiming a milestone complete.
