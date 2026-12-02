# Testing and verification

## Recorded results · 2 December 2026

| Check | Result |
| --- | --- |
| Maven and Java | Seven JUnit tests passed with a PostgreSQL 17.12 test database. The same suite passed using Testcontainers |
| Java runtime in Compose | The application built and ran in Eclipse Temurin 21 containers |
| Python | Seven Pytest cases passed |
| Frontend | Two Vitest tests passed. TypeScript checks and the Vite production build passed |
| Browser | Three Playwright tests passed against the built Compose frontend using Edge. Tests covered the owner workflow, mobile supervisor navigation, Kannada, offline queueing, conflict display and service-worker reload |
| Compose | PostgreSQL, backend, frontend and Flask health checks all passed |
| Persistence | The running Compose app produced ₹800 for the Ramesh scenario. All six ledger entries and the same balance survived a restart of the four services |
| Seed | Fifteen fictional workers were loaded. A second seed operation inserted no new records |
| Dependency audit | npm reported zero known advisories in the installed dependency tree during verification |

The finance tests cover fractional sessions, breaks, rate priority, preserved historical rates, opening balances, posted advances, partial and full payments, competing requests, duplicate payment keys, reversals, batch rollback, ledger immutability, farm isolation and token revocation. The verified end-to-end fixture used four wage credits and two debits. After checking the ledger and dashboard, the entire stack restarted and returned the same entries.

### Synthetic timing sample

Thirty sequential requests per endpoint crossed the loopback Nginx proxy. The local Docker database contained 16 synthetic workers, including the acceptance worker. No load was generated in parallel. This sample is a local baseline without a throughput or production capacity estimate.

| Endpoint | Median | p95 |
| --- | ---: | ---: |
| Dashboard summary | 12.8 ms | 22.2 ms |
| Six-entry employee ledger | 11.6 ms | 14.3 ms |

## Run the suites again

From the root with dependencies installed and Docker running:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\test.ps1 -UseTestcontainers
```

For native integration tests, set `AGRILEDGER_TEST_DB_URL`, `AGRILEDGER_TEST_DB_USER` and `AGRILEDGER_TEST_DB_PASSWORD` to a dedicated PostgreSQL test database. Java integration tests insert synthetic rows. The wage unit tests still run if neither a test database nor the Testcontainers switch is configured.

For browser checks against a running Compose stack, install Chromium once in the frontend directory with `npx playwright install chromium`. Set `E2E_URL` to the frontend URL and `E2E_REQUIRE_SW=1` to verify installation and cached-shell behavior. The startup scripts load the account bootstrap passwords from the local `.env`.

```powershell
$env:E2E_URL = 'http://127.0.0.1:5173'
$env:E2E_REQUIRE_SW = '1'
powershell -ExecutionPolicy Bypass -File .\scripts\test.ps1 -EndToEnd
```

To use an installed Edge browser instead of Playwright Chromium, set `E2E_CHROMIUM_CHANNEL=msedge`. The browser tests use disposable browser contexts and create fictional employee and task records. Run them on a test or demo instance.
