# AgriLedger

AgriLedger tracks attendance, earned wages, irregular payments and running balances for a farm workforce. Owners manage the ledger and reports. Supervisors record work and view attendance.

Owners can also manage plantation finances, stock, purchases, harvests, processing and sales. See the [plantation workflow guide](docs/PLANTATION_WORKFLOWS.md) and the [implementation checklist](IMPLEMENTATION_CHECKLIST.md).

![AgriLedger dashboard](docs/screenshots/dashboard.png)

[Mobile attendance screenshot](docs/screenshots/mobile-attendance.png)

## Start on Windows

### Windows setup and launcher

1. Install [Docker Desktop for Windows](https://docs.docker.com/desktop/setup/install/windows-install/) with Linux containers.
2. Double-click `AgriLedger-Setup.exe`. It creates an **AgriLedger** desktop shortcut. On a fresh installation, setup offers to copy the initial `owner` password. You can also find it under `OWNER_PASSWORD` in `%LOCALAPPDATA%\AgriLedger\app\.env`.
3. Double-click **AgriLedger** on the desktop. The launcher starts Docker Desktop if needed and opens the site after its services are healthy. The first launch may need internet access to download Docker images and build dependencies.

Setup run from inside an existing AgriLedger checkout with a `.env` uses that checkout and its database. Setup run on a new PC installs its bundled project and starts with an empty database. The local `.env` and database records are kept on the original PC.

To build both executables from a checkout, run `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-windows.ps1`. The files are written to `.local\windows`. Only the setup executable is needed for a new PC.

### From a source checkout

1. Start Docker Desktop and wait for its engine.
2. From this directory, run:

   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\setup.ps1
   docker compose up --build
   ```

3. Open [AgriLedger](http://127.0.0.1:5173). Sign in with `owner` or `supervisor`. The setup script creates a different local password for each account in `.env` under `OWNER_PASSWORD` and `SUPERVISOR_PASSWORD`.
4. To load the 15 fictional demo workers after the backend is healthy, use the command in the [development guide](docs/DEVELOPMENT.md#synthetic-demo-data). Use a separate local database for actual workers.

The default API base is `http://127.0.0.1:8080/api/v1`. Development [Swagger UI](http://127.0.0.1:8080/swagger-ui.html) and the [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs) document routes and request bodies. The [Postman collection](docs/AgriLedger.postman_collection.json) exercises the wage and payment scenario.

### Record expenses from a sentence

Install and open [Ollama for Windows](https://docs.ollama.com/windows), then run `ollama pull qwen2.5:3b` once. AgriLedger uses the local Ollama API. The first model download needs internet access.

Open **Finance → Type an expense** and enter a note such as “Fertilizer sprayed today. Fertilizer ₹1,000 and labour ₹1,000.” Select **Preview expenses**, review the date, amounts, categories and payment account, then select **Post expenses**. This posts the approved amounts to Finance. Use it for paid costs you have yet to record through Finance, Inventory, or Payroll.

## What you can do

- Manage employees, employment status, task categories and dated wage rates.
- Record completed sessions or clock workers in and out. Review wage estimates, save batches, and correct attendance with a reason.
- Record partial and full payments, confirm advance amounts, print receipts, and reverse incorrect payments.
- Review statements with running balances, opening entries and adjustments. Export attendance, wages and payment reports to CSV.
- View workforce metrics and review possible duplicate or unusual payments in the analytics report.
- Switch between English and Kannada or use the dark theme. The core interface supports phone and desktop layouts.
- Draft manual attendance offline while signed in. The browser submits drafts on reconnect and shows conflicts for review.

## Project map

| Component | Stack |
| --- | --- |
| `backend` | Java 21, Spring Boot 4.0.10, Spring Security JWT, Spring Data JPA, Hibernate, JDBC, Flyway, Maven Wrapper 3.9.14 |
| `frontend` | React, TypeScript, Vite, Tailwind, TanStack Query, React Router, React Hook Form, Zod, Recharts, i18next |
| `analytics-service` | Python 3.13, Flask, Pandas, NumPy, Gunicorn and Waitress |
| Data and automation | PostgreSQL 17, Docker Compose, GitHub Actions, PowerShell |

Use the [architecture](docs/ARCHITECTURE.md), [database map](docs/DATABASE.md), [business rules](docs/BUSINESS_RULES.md), [API guide](docs/API.md), [user guide](docs/USER_GUIDE.md), [development and native startup guide](docs/DEVELOPMENT.md), [deployment and backup guide](docs/DEPLOYMENT.md), [testing record](docs/TESTING.md), and [interview guide](INTERVIEW_GUIDE.md). Direct Java dependencies and managed overrides live in the POM, the npm dependency tree is locked, and Python requirements are pinned.

See the [project status](PROJECT_STATUS.md) for a consolidated handoff and [TASKS.md](TASKS.md) for the checklist.
