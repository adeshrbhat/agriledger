# Plantation implementation checklist

- [x] Existing repository, technology, schema and deployment reviewed
- [x] Safe Git checkpoint and [feature gap analysis](FEATURE_REQUIREMENTS.md)
- [x] Additive plantation, financial and inventory data model
- [x] Balanced postings, cash/bank accounts, supplier and buyer settlements, budgets and loan movements
- [x] Labour ledger integration, dated wage allocation, work assignments and duplicate-safe payroll approval
- [x] Purchases, weighted-average usage, stock transfers, harvest, processing, sales and reversals
- [x] Equipment register, service costs, manual field and market records, in-app alerts and journal documents
- [x] Unified statement preview and PDF, XLSX, DOCX, CSV, printable HTML and ZIP
- [x] Isolated [integration, format, browser and restore verification](docs/PLANTATION_VALIDATION.md)

## Remaining requirements

| Brief areas | Remaining work |
| --- | --- |
| Finance and ownership | Draft/approval workflow, recurring expenses and templates, cost allocations across several scopes, bank reconciliation/import, configurable cash-basis P&L, accounting period closes, invoice terms and aging dashboards, loan schedules, finished multi-owner approval/capital/distribution workflows |
| Labour | Salaries, daily, overtime, piece and contract wage rules; payroll items such as allowances and deductions, configurable advance recovery plans, scheduled/bulk payroll payments, worker groups and contractors, richer attendance statuses and approvals, dedicated self-service payslips |
| Inventory and trade | Purchase orders, quotations, partial receipts, inventory opening imports, unit conversions, inventory count and reserves, batch-level FIFO/FEFO and expiry quarantine, warehouse receiving approvals, returns with recovery, sales invoices and detailed taxes |
| Plantation operations | Detailed land/crop and production fields, field and harvest photo attachments, explicit activity-level cost links, processing yield and by-product details, posted depreciation, equipment corrections/disposal, verified external weather and market feeds. Manual market records accept a source. The [official AGMARKNET catalogue](https://data.gov.in/catalog/current-daily-price-various-commodities-various-markets-mandi) is a candidate for live coverage and credentials verification |
| Reports and administration | Every specialized report and filter from the brief, fixed-date cash-basis and accounting export options, asynchronous jobs above the current 10,000-row snapshot limit, audit history UI, formal viewer interoperability, complete Kannada document translation |
| Production and advanced | Additional roles and plantation assignments, MFA, malware scanning, notification preferences and external delivery, automatic backups and organization imports/exports, offline finance/harvest/stock queues, OCR, forecasting, AI assistance and voice entry |

Mark a workflow complete only once the UI, API, data and tests agree.
