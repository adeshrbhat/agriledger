# Deployment and backups

Compose binds the frontend and debug API to loopback. For a network deployment, use an HTTPS reverse proxy, route only the frontend, and set `SPRING_PROFILES_ACTIVE=prod`. Set `CORS_ORIGINS` to the exact public frontend origin, including its HTTPS scheme. Keep PostgreSQL and Flask private. Set externally managed secrets and protect the initial account passwords. Use a dedicated deployment and database for real data. Restrict database administrator credentials and use a limited application account in production. Configure reverse-proxy request and login rate limits when exposing the application beyond one trusted network.

For more than one replica, add an explicit external source-based rate limit at the proxy. Per-account lockouts are shared through PostgreSQL. Keep database migrations under a privileged operator and backups under a separate operator identity if your deployment supports that split.

## Backup

This Windows-compatible example saves the custom-format dump inside the container, then copies its bytes to the host.

```powershell
New-Item -ItemType Directory -Force backups
docker compose exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc -f /tmp/agriledger.dump'
docker compose cp postgres:/tmp/agriledger.dump backups/agriledger.dump
```

Connect the dump to your secure backup policy. Restore a copy to a fresh database and verify balances before promoting it.

```powershell
docker compose cp backups/agriledger.dump postgres:/tmp/agriledger-restore.dump
docker compose exec -T postgres sh -c 'createdb -U "$POSTGRES_USER" agriledger_restore'
docker compose exec -T postgres sh -c 'pg_restore --exit-on-error -U "$POSTGRES_USER" -d agriledger_restore /tmp/agriledger-restore.dump'
```

The restore creates the schema, data and ledger trigger in PostgreSQL's restore order. Existing volume contents are preserved. Use `docker compose stop` to stop the stack.
