ALTER TABLE payments ADD COLUMN payment_type varchar(8) NOT NULL DEFAULT 'PARTIAL'
    CHECK (payment_type IN ('FULL','PARTIAL','ADVANCE'));
UPDATE payments SET payment_type='ADVANCE' WHERE advance_amount>0;
ALTER TABLE ledger_entries ADD COLUMN request_key uuid, ADD COLUMN request_hash text;
ALTER TABLE ledger_entries ADD UNIQUE (farm_id,employee_id,request_key);
ALTER TABLE ledger_entries ADD CHECK ((request_key IS NULL AND request_hash IS NULL)
    OR (request_key IS NOT NULL AND request_hash IS NOT NULL AND kind IN ('OPENING','ADJUSTMENT')));
