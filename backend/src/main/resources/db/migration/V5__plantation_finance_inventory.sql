CREATE TABLE plantations (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    name varchar(120) NOT NULL,
    location varchar(220) NOT NULL DEFAULT '',
    survey_number varchar(80) NOT NULL DEFAULT '',
    area numeric(15,3) NOT NULL CHECK (area > 0),
    unit varchar(12) NOT NULL CHECK (unit IN ('ACRE','GUNTA','HECTARE','SQ_FT')),
    notes varchar(500) NOT NULL DEFAULT '',
    active boolean NOT NULL DEFAULT true,
    UNIQUE(farm_id,id), UNIQUE(farm_id,name)
);
CREATE TABLE plantation_blocks (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    plantation_id bigint NOT NULL,
    name varchar(120) NOT NULL,
    crop varchar(100) NOT NULL,
    area numeric(15,3) NOT NULL CHECK (area > 0),
    trees integer NOT NULL CHECK (trees >= 0),
    productive_trees integer NOT NULL CHECK (productive_trees BETWEEN 0 AND trees),
    UNIQUE(farm_id,plantation_id,id), UNIQUE(farm_id,plantation_id,name),
    FOREIGN KEY(farm_id,plantation_id) REFERENCES plantations(farm_id,id)
);
CREATE TABLE business_contacts (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    name varchar(120) NOT NULL,
    kind varchar(10) NOT NULL CHECK (kind IN ('BUYER','SUPPLIER','BOTH')),
    phone varchar(24) NOT NULL DEFAULT '',
    notes varchar(500) NOT NULL DEFAULT '',
    UNIQUE(farm_id,id), UNIQUE(farm_id,name)
);
CREATE TABLE business_accounts (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    code varchar(60) NOT NULL,
    name varchar(120) NOT NULL,
    kind varchar(20) NOT NULL CHECK (kind IN ('CASH','BANK','INCOME','EXPENSE','RECEIVABLE','PAYABLE','INVENTORY','EQUITY','LOAN','ASSET','COGS','WAGES_PAYABLE','WORKER_ADVANCE')),
    masked_number varchar(12) NOT NULL DEFAULT '',
    UNIQUE(farm_id,id), UNIQUE(farm_id,code), UNIQUE(farm_id,name)
);
CREATE FUNCTION seed_business_accounts(workspace bigint) RETURNS void LANGUAGE sql AS $$
    INSERT INTO business_accounts(farm_id,code,name,kind)
    SELECT workspace,code,name,kind FROM (VALUES
        ('CASH','Farm cash','CASH'),('SALES','Crop sales','INCOME'),('OTHER_INCOME','Other operating income','INCOME'),
        ('OPERATIONS','Farm operating costs','EXPENSE'),('LABOUR','Labour wages','EXPENSE'),
        ('INTEREST','Loan interest','EXPENSE'),('BUYERS','Accounts receivable','RECEIVABLE'),
        ('SUPPLIERS','Accounts payable','PAYABLE'),('STOCK','Stock on hand','INVENTORY'),
        ('CAPITAL','Owner capital','EQUITY'),('COGS','Cost of goods sold','COGS'),
        ('WAGES_PAYABLE','Worker net obligations','WAGES_PAYABLE'),('WORKER_ADVANCE','Worker advances','WORKER_ADVANCE'),
        ('LABOUR_CLEARING','Unassigned labour payment funding','ASSET')
    ) AS defaults(code,name,kind)
    ON CONFLICT (farm_id,code) DO NOTHING;
$$;
SELECT seed_business_accounts(id) FROM farms;
CREATE FUNCTION initialize_business_accounts() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM seed_business_accounts(NEW.id);
    RETURN NEW;
END;
$$;
CREATE TRIGGER initialize_business_accounts AFTER INSERT ON farms FOR EACH ROW EXECUTE FUNCTION initialize_business_accounts();

CREATE TABLE business_journals (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    posted_on date NOT NULL,
    kind varchar(32) NOT NULL,
    description varchar(500) NOT NULL,
    plantation_id bigint,
    block_id bigint,
    contact_id bigint,
    document_id bigint,
    reverses_id bigint,
    due_on date,
    reference varchar(120) NOT NULL DEFAULT '',
    payment_method varchar(18),
    request_key uuid,
    request_hash text,
    source_key varchar(120),
    recorded_by bigint NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(farm_id,id), UNIQUE(farm_id,request_key), UNIQUE(farm_id,source_key), UNIQUE(farm_id,reverses_id),
    CHECK (block_id IS NULL OR plantation_id IS NOT NULL),
    CHECK ((request_key IS NULL) = (request_hash IS NULL)),
    FOREIGN KEY(farm_id,plantation_id) REFERENCES plantations(farm_id,id),
    FOREIGN KEY(farm_id,plantation_id,block_id) REFERENCES plantation_blocks(farm_id,plantation_id,id),
    FOREIGN KEY(farm_id,contact_id) REFERENCES business_contacts(farm_id,id),
    FOREIGN KEY(farm_id,document_id) REFERENCES business_journals(farm_id,id),
    FOREIGN KEY(farm_id,reverses_id) REFERENCES business_journals(farm_id,id),
    FOREIGN KEY(farm_id,recorded_by) REFERENCES users(farm_id,id)
);
CREATE INDEX business_journals_by_date ON business_journals(farm_id,posted_on,id);
CREATE INDEX business_journals_documents ON business_journals(farm_id,document_id);
CREATE TABLE business_lines (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL,
    journal_id bigint NOT NULL,
    account_id bigint NOT NULL,
    amount numeric(20,2) NOT NULL CHECK (amount <> 0),
    FOREIGN KEY(farm_id,journal_id) REFERENCES business_journals(farm_id,id),
    FOREIGN KEY(farm_id,account_id) REFERENCES business_accounts(farm_id,id)
);
CREATE INDEX business_lines_journal ON business_lines(farm_id,journal_id);
CREATE INDEX business_lines_account ON business_lines(farm_id,account_id,journal_id);
CREATE FUNCTION verify_business_journal() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE journal bigint;
BEGIN
    IF TG_TABLE_NAME='business_journals' THEN journal := NEW.id;
    ELSE journal := NEW.journal_id;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM business_lines WHERE farm_id=NEW.farm_id AND journal_id=journal
        GROUP BY journal_id HAVING count(*)>=2 AND sum(amount)=0) THEN
        RAISE EXCEPTION 'Unbalanced business journal %',journal USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER journal_has_balanced_lines AFTER INSERT ON business_journals
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION verify_business_journal();
CREATE CONSTRAINT TRIGGER appended_lines_balance AFTER INSERT ON business_lines
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION verify_business_journal();
CREATE TRIGGER business_journal_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON business_journals
FOR EACH STATEMENT EXECUTE FUNCTION prevent_ledger_rewrite();
CREATE TRIGGER business_line_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON business_lines
FOR EACH STATEMENT EXECUTE FUNCTION prevent_ledger_rewrite();

CREATE TABLE business_budgets (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    name varchar(120) NOT NULL,
    from_date date NOT NULL,
    to_date date NOT NULL CHECK (to_date >= from_date),
    amount numeric(20,2) NOT NULL CHECK (amount > 0),
    plantation_id bigint,
    account_id bigint,
    threshold integer NOT NULL CHECK (threshold BETWEEN 1 AND 100),
    FOREIGN KEY(farm_id,plantation_id) REFERENCES plantations(farm_id,id),
    FOREIGN KEY(farm_id,account_id) REFERENCES business_accounts(farm_id,id)
);
CREATE TABLE stock_warehouses (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    name varchar(120) NOT NULL,
    plantation_id bigint,
    UNIQUE(farm_id,id), UNIQUE(farm_id,name),
    FOREIGN KEY(farm_id,plantation_id) REFERENCES plantations(farm_id,id)
);
CREATE TABLE stock_items (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    name varchar(120) NOT NULL,
    sku varchar(60) NOT NULL,
    category varchar(80) NOT NULL,
    kind varchar(15) NOT NULL CHECK (kind IN ('INPUT','CONSUMABLE','RAW','FINISHED')),
    unit varchar(30) NOT NULL,
    reorder_level numeric(15,3) NOT NULL CHECK (reorder_level >= 0),
    UNIQUE(farm_id,id), UNIQUE(farm_id,sku)
);
CREATE TABLE stock_operations (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    posted_on date NOT NULL,
    kind varchar(16) NOT NULL CHECK (kind IN ('OPENING','PURCHASE','CONSUME','TRANSFER','HARVEST','PROCESS','SALE','LOSS','REVERSAL')),
    description varchar(500) NOT NULL,
    reference varchar(120) NOT NULL DEFAULT '',
    batch varchar(80) NOT NULL DEFAULT '',
    expires_on date,
    plantation_id bigint,
    block_id bigint,
    journal_id bigint,
    reverses_id bigint,
    recorded_by bigint NOT NULL,
    request_key uuid NOT NULL,
    request_hash text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(farm_id,id), UNIQUE(farm_id,request_key), UNIQUE(farm_id,journal_id), UNIQUE(farm_id,reverses_id),
    CHECK (block_id IS NULL OR plantation_id IS NOT NULL),
    FOREIGN KEY(farm_id,plantation_id) REFERENCES plantations(farm_id,id),
    FOREIGN KEY(farm_id,plantation_id,block_id) REFERENCES plantation_blocks(farm_id,plantation_id,id),
    FOREIGN KEY(farm_id,journal_id) REFERENCES business_journals(farm_id,id),
    FOREIGN KEY(farm_id,reverses_id) REFERENCES stock_operations(farm_id,id),
    FOREIGN KEY(farm_id,recorded_by) REFERENCES users(farm_id,id)
);
CREATE INDEX stock_operations_by_date ON stock_operations(farm_id,posted_on,id);
CREATE TABLE stock_moves (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL,
    operation_id bigint NOT NULL,
    item_id bigint NOT NULL,
    warehouse_id bigint NOT NULL,
    quantity numeric(18,3) NOT NULL CHECK (quantity <> 0),
    value numeric(20,2) NOT NULL,
    CHECK (quantity * value >= 0),
    FOREIGN KEY(farm_id,operation_id) REFERENCES stock_operations(farm_id,id),
    FOREIGN KEY(farm_id,item_id) REFERENCES stock_items(farm_id,id),
    FOREIGN KEY(farm_id,warehouse_id) REFERENCES stock_warehouses(farm_id,id)
);
CREATE INDEX stock_moves_balance ON stock_moves(farm_id,item_id,warehouse_id,operation_id);
CREATE INDEX stock_moves_operation ON stock_moves(farm_id,operation_id);
CREATE TRIGGER stock_operation_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON stock_operations
FOR EACH STATEMENT EXECUTE FUNCTION prevent_ledger_rewrite();
CREATE TRIGGER stock_move_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON stock_moves
FOR EACH STATEMENT EXECUTE FUNCTION prevent_ledger_rewrite();
