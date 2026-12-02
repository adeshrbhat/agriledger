ALTER TABLE business_journals ADD COLUMN employee_id bigint;
ALTER TABLE business_journals ADD FOREIGN KEY(farm_id,employee_id) REFERENCES employees(farm_id,id);
ALTER TABLE payments ADD COLUMN business_account_id bigint;
ALTER TABLE payments ADD FOREIGN KEY(farm_id,business_account_id) REFERENCES business_accounts(farm_id,id);

INSERT INTO business_journals(farm_id,posted_on,kind,description,source_key,recorded_by,employee_id,created_at)
SELECT l.farm_id,l.entry_date,'WORKER_'||l.kind,'Worker ledger #'||l.id,'worker-ledger:'||l.id,l.recorded_by,l.employee_id,l.created_at
FROM ledger_entries l WHERE l.amount<>0 ORDER BY l.id;

INSERT INTO business_lines(farm_id,journal_id,account_id,amount)
SELECT l.farm_id,j.id,a.id,line.amount
FROM ledger_entries l JOIN business_journals j ON j.farm_id=l.farm_id AND j.source_key='worker-ledger:'||l.id
CROSS JOIN LATERAL (VALUES
    ('WAGES_PAYABLE',-l.amount),
    (CASE WHEN l.kind IN ('PAYMENT','REVERSAL') THEN 'LABOUR_CLEARING'
          WHEN l.kind='OPENING' THEN 'CAPITAL' ELSE 'LABOUR' END,l.amount)
) AS line(code,amount)
JOIN business_accounts a ON a.farm_id=l.farm_id AND a.code=line.code;
