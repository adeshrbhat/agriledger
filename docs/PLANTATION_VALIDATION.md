# Plantation validation

The upgrade was developed on a separate Compose stack and tested against empty disposable PostgreSQL databases. A custom-format backup of the original local database was restored into a separate test database. Applying migrations V5–V10 preserved employee, attendance, payment and ledger row counts. The restored worker ledger reconciled to the new financial journal by source key.

Release verification passed 12 JUnit tests, 9 Pytest tests, 2 Vitest tests and 4 Playwright tests. A separate integration smoke check generated all 27 statement types and verified 34 report sections, attachment validation and downloading, and snapshot consistency. The original local instance then upgraded through V10 with both workspaces available, unchanged original record counts and balanced journal totals.

The regression suite exercises:

- Dated wages, offline attendance, worker removal and restoration, payment idempotency, cash-backed worker payments and duplicate payroll prevention
- Balanced accrual journals, account transfers without operating income, a partial supplier settlement and bank-style opening and closing balances
- Stock purchases, conservation during transfers, concurrent overissue protection, harvest, processing, sales and stock reversals
- Farm and role isolation, Excel formula handling, attachment validation and an unchanged statement snapshot after another transaction is posted
- Browser selection and download of PDF, XLSX, DOCX, CSV, HTML and ZIP, plus the existing worker and mobile supervisor workflows
- A 1,500-row PDF and XLSX in the export service

## Limits of verification

The replay used local Windows Docker Compose, PostgreSQL 17, Java 21 containers and Edge. It checked actual PDF headers, PDF pagination, XLSX cells, DOCX tables, CSV content and ZIP contents. Formal Office and LibreOffice compatibility review, long-running load tests, and a remote installation remain open.
