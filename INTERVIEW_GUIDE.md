# AgriLedger interview guide

## The problem

A farm with ten to fifteen workers pays by the hour and task. Small withdrawals happen throughout the month. A durable statement matters because part of today's wages might settle next month.

## Discuss the design

- **Why a modular monolith?** A completed shift, wage entry and audit log must commit together. Keeping those operations inside one Spring transaction avoids coordinating writes across services.
- **Why use Python at all?** Pandas and NumPy simplify grouped analytics and review flags. Flask consumes structured input from Java and has no ability to write the ledger.
- **Why JPA and JDBC?** JPA supplies a pessimistic repository lock at the worker boundary. SQL makes the window functions, filtering and explicit projections easy to inspect. Both use the same transaction and datasource.
- **How does the app calculate money?** It stores paid minutes, chooses a dated rate and rounds the final session once with `BigDecimal`. It saves the rate snapshot so a later raise leaves historical work intact.
- **How do concurrent payments work?** Both transactions acquire the worker lock. The later transaction sees the earlier transaction's balance before deciding whether an advance was authorized. The database binds idempotency keys to requests and allows one debit and reversal per payment.
- **How do backdated entries affect a statement?** The window function orders entries by date and ID. Each statement computes that order before applying filters.
- **How is authorization enforced?** JWTs carry the account identity and farm. Spring checks revocation and role, and owner-only handlers check the current actor. SQL scopes reads by farm and foreign keys scope references.
- **What can break?** Incorrect imports, unavailable analytics, changed credentials and competing writes have separate protections. E2E uses the running app. PostgreSQL integration tests check locking, rollback and unique constraints rather than emulating them.

## Interview exercises

1. Explain why changing a row's wage in place would break traceability.
2. Draw the SQL and Spring transaction sequence when two workers are included in one attendance batch.
3. Explain how a ₹700 payment against ₹500 available becomes a record with a ₹200 approved advance portion.
4. Adapt the design to support editing one incorrectly dated shift while preserving every original financial entry.
5. Describe how you'd introduce offline drafts and identity-aware multi-farm account administration.
6. Walk through login, attendance and payments in Swagger or with the Postman collection. Use the [testing record](docs/TESTING.md) for results you can cite.
