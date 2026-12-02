# Plantation security checklist

- Owner-only financial, stock, statement, equipment and document endpoints. Assignment changes remain farm-scoped for the supervisor role.
- Every record lookup uses the authenticated farm ID and foreign keys enforce organization boundaries on new journals, stock moves and reference records.
- Financial journals are append-only. A deferred PostgreSQL trigger rejects postings whose debit and credit totals differ. Stock postings lock the farm and verify the resulting position before writing.
- Worker source journals and stock-linked journals use source corrections. Retryable payment, payroll, journal and stock writes carry a unique key.
- Statement snapshots are scoped to both the requesting owner and organization. Access expires after 45 minutes. Nginx and the API use authenticated downloads, and report downloads use `Cache-Control: no-store`.
- CSV sanitizes formula-like user strings. Excel uses explicit string cells for user text. HTML and PDF escape user values. Uploads check size, ownership and signatures and use attachment downloads with `nosniff`.
- Keep production behind HTTPS, keep PostgreSQL and Python private, provision strong accounts, and configure separate credentials and routine backups.

## Pending security and operations work

Custom roles and plantation membership, MFA, file malware scanning, access-controlled object storage, automatic backup schedules, background export jobs, native viewer interoperability review and external penetration testing remain open. Local download access expires at 45 minutes. Expired snapshots are purged when their owner makes a new preview; strict retention policies should also schedule database cleanup.
