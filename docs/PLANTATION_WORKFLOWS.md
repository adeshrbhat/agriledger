# Using AgriLedger for plantation operations

## Set up your workspace

1. Sign in as owner. Open **Plantation operations** and register each estate. Under **Blocks**, add the crop and tree counts using the plantation's land unit.
2. Add suppliers and buyers under **Buyers and suppliers**.
3. Open **Farm finances → Accounts** to add bank accounts, income and expense categories, loan accounts or fixed-asset accounts. The bank form accepts only the last four digits. Use **Entry → OPENING** to enter a known opening cash or bank balance.
4. Open **Stock and warehouses → Warehouses** to add storage locations. Under **Items**, register each item and choose one base measurement unit. Enter opening quantities and their total value through **Stock entry**.

## Record money and wages

- **Finance → Entry** supports cash income and expenses, credit income and expenses, partial collections and supplier settlements, bank transfers, opening balances, owner contributions and withdrawals, loans and fixed-asset purchases. Select the appropriate accounts and choose a plantation and block when the entry is attributable.
- **Transactions** shows journals and their equal debit and credit totals. Use **Reverse** to append a correction. For entries linked to stock or wages, use the source workflow. Equipment-linked journal corrections need an explicit equipment correction workflow.
- **Documents** accepts PDF, JPEG or PNG receipts and invoices on a posted journal. Each document can be up to 5 MB. Use the document's name to download it.
- **Work planning** lets owners and supervisors assign work. In **Attendance**, owners can tag a completed or live session with a plantation and block. Completed sessions already post wage liabilities and labour expense. **Work planning → Payroll** approves unassigned earnings for a date range into a payroll run without posting the wage expense again.
- **Payments** remains the place to pay a worker or approve an advance. Choose the account the money came from. Historical payments and new payments saved without an account appear under **Unassigned labour payment funding**, because the actual account is unknown.

## Manage stock and operations

- **Purchase** adds stock and posts a cash withdrawal or a supplier payable. **Consume** issues agricultural inputs at weighted-average cost and allocates the expense to the selected plantation or block.
- **Transfer** moves stock and its value between locations without posting income or expense. **Loss** records an inventory write-off.
- **Harvest** requires a plantation and a raw produce item. **Process** deducts raw stock, creates finished stock and capitalizes any additional direct cost you record. **Sale** deducts stock, posts the cost of the goods sold and records revenue against cash or a buyer receivable.
- Movement quantities use the item's base unit. Stock history stores batch and expiry details on the source operation. Stock is valued by item and warehouse. To reverse a completed stock operation, reverse later active moves at the affected positions first.
- Under **Plantation operations → Equipment**, register equipment and log servicing. The displayed book value is a straight-line estimate. Under **Field records**, record activity, irrigation, rainfall, crop health and market observations. Enter a source and unit for measured rainfall or market prices.
- **Notifications** shows the recorded low-stock items, due invoices, services and unpaid wage balances. Budget warnings appear in **Finance → Budgets**.

## Build and download a statement

1. Open **Statements & Downloads**. Select a date preset or enter exact dates. The selected end date is included. The Indian financial year starts April 1.
2. Choose one or more sections or select a combined statement. Under **Advanced filters**, choose a plantation, block, account, worker, stock item, warehouse or contact. Each filter applies to sections that use that dimension.
3. Choose **Preview statement**. Cash and worker statements use transactions posted before the period for opening balances. The filtered plantation labour statement includes attributed work entries, and unassigned payments appear in the unfiltered worker statement.
4. Choose PDF, XLSX, DOCX, CSV, HTML or ZIP and select **Download statement**. All downloads use the same authorized snapshot as the preview. **Print statement** uses the full HTML version.
5. A preview displays the first 50 rows of each section. Exports include the full selection up to 10,000 rows. Generate a new preview when the previous one expires.

These account reports are generated from AgriLedger's own postings. Review an account statement against the bank or cash register during reconciliation.
