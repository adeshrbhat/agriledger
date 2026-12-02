# Wages, payments and ledger

## Wage rate and rounding

For the work date, Java selects the latest effective employee-task rate, then the latest task default, then the employee default. An owner can supply a session-specific rate and reason. Java calculates `hourly rate × paid minutes ÷ 60` and rounds once to two decimals with `HALF_UP`. For example, 45 minutes at ₹73.75 earns ₹55.31.

A finalized session keeps its rate through future rate changes and time corrections. An owner correction that changes the task or date resolves the rate for the corrected work. A correction on the same date posts the difference in earnings. Moving a session to another date reverses wages on the old date and credits the corrected date. Overnight work needs two same-date segments. An owner can manually close an earlier open session with a reason.

## Payment

```mermaid
flowchart LR
    A[Preview employee balance] --> B[Submit payment and UUID key]
    B --> C[Lock employee and check for replay]
    C --> D[Recalculate dated availability]
    D --> E{Advance exceeds approval?}
    E -->|Yes| F[Ask for updated approval]
    E -->|No| G[Append debit and audit with payment]
```

An advance needs explicit owner approval of a maximum amount. For a backdated payment, available wages are the lowest end-of-day running balance on or after the payment date, floored at zero. This detects a historical shortfall that today's total can hide. The final preview is informational and the transaction checks availability again under a row lock. A reversal enters a compensating credit on the reversal date and requires an owner and a reason. The software records payments made outside the app.

Editing a payment reverses the original on its recorded date and books one linked replacement in the same transaction. The preview and balance check exclude the original payment. The replacement still needs advance confirmation when it exceeds available wages.

## Balance

```mermaid
flowchart LR
    O[Opening balance] --> L[Employee subledger]
    W[Wages and signed corrections] --> L
    P[Payments and reversals] --> L
    A[Signed adjustments] --> L
    L --> B[Running balance by date and entry ID]
```

Opening balance plus earnings plus signed adjustments minus net payments gives the current balance. Positive amounts are wages payable. Negative amounts are outstanding advances or other explicitly recorded negative adjustments. The dashboard totals employee payables and negative balances separately. Monthly charts filter dated entries while the current balance includes all dates. Statements apply date filters after calculating running balances.
