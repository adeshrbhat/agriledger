# Local development

## Required tools

Use a Java 21 JDK, Node 24 with npm, Python 3.13, PostgreSQL 17 and Git. Docker Desktop is needed only for the Compose workflow and optional Testcontainers. Maven Wrapper downloads Maven.

```powershell
java --version
node --version
npm.cmd --version
python --version
python -m pip --version
git --version
docker --version
docker compose version
.\backend\mvnw.cmd --version
```

Confirm the Java version printed by Maven. If `JAVA_HOME` points to a different JDK, set it to the Java 21 directory for the current PowerShell session.

## Windows native startup

1. Install PostgreSQL 17 with the Windows installer or use an existing PostgreSQL 17 server. From `psql` as a database administrator, run the following once. The interactive prompt keeps the password out of shell history.

   ```sql
   CREATE ROLE agriledger LOGIN;
   \password agriledger
   CREATE DATABASE agriledger OWNER agriledger;
   ```

2. Run `powershell -ExecutionPolicy Bypass -File .\scripts\setup.ps1 -Native`. Update `.env` to match the PostgreSQL role, password and connection. The scripts expect unquoted `KEY=value` lines.
3. Open separate PowerShell sessions and run these from the project directory:

   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 Backend
   powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 Analytics
   powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 Frontend
   ```

4. Open [the local UI](http://127.0.0.1:5173). Check [backend health](http://127.0.0.1:8080/actuator/health) and [analytics health](http://127.0.0.1:5000/health).

## Environment variables

| Variables | Purpose |
| --- | --- |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | PostgreSQL connection. Compose sets the internal host |
| `JWT_SECRET` | Generated secret of at least 32 UTF-8 bytes |
| `ANALYTICS_KEY`, `ANALYTICS_URL` | Shared internal secret (at least 24 characters) and Flask location |
| `OWNER_PASSWORD`, `SUPERVISOR_PASSWORD` | Initial passwords for the `owner` and `supervisor` accounts |
| `FARM_NAME` | Initial farm name |
| `BACKEND_PORT`, `FRONTEND_PORT`, `ANALYTICS_PORT` | Native listener and Compose host port settings. The analytics port is private in Compose |
| `SPRING_PROFILES_ACTIVE` | `dev` for local development, `prod` to disable interactive API docs |
| `CORS_ORIGINS` | Optional comma-separated allowlist for a separate development client |

Changing bootstrap environment passwords after a user exists does not reset that user. Use the account reset in **Settings**.

## Synthetic demo data

Start the app so Flyway and the initial owner account are ready. Load the fixtures into a dedicated demo database.

```powershell
Get-Content -Raw -Encoding UTF8 .\database\seed\demo.sql |
  docker compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

For native PostgreSQL, run `psql -h 127.0.0.1 -U agriledger -d agriledger -f database/seed/demo.sql`. Seed data is synthetic and marked as demo data. Re-executing the script performs no new inserts once the farm seed completes.

VS Code recommends extensions in `.vscode/extensions.json`. See [testing](TESTING.md) for native checks and [deployment](DEPLOYMENT.md) for backups.
