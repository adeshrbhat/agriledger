ALTER TABLE work_sessions ADD COLUMN plantation_id bigint;
ALTER TABLE work_sessions ADD COLUMN block_id bigint;
ALTER TABLE work_sessions ADD CHECK (block_id IS NULL OR plantation_id IS NOT NULL);
ALTER TABLE work_sessions ADD FOREIGN KEY(farm_id,plantation_id) REFERENCES plantations(farm_id,id);
ALTER TABLE work_sessions ADD FOREIGN KEY(farm_id,plantation_id,block_id) REFERENCES plantation_blocks(farm_id,plantation_id,id);

CREATE TABLE work_assignments (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    employee_id bigint NOT NULL,
    task_id bigint NOT NULL,
    work_date date NOT NULL,
    plantation_id bigint,
    block_id bigint,
    status varchar(14) NOT NULL DEFAULT 'SCHEDULED' CHECK(status IN ('SCHEDULED','IN_PROGRESS','COMPLETED','CANCELLED')),
    notes varchar(500) NOT NULL DEFAULT '',
    assigned_by bigint NOT NULL,
    UNIQUE(farm_id,id),
    CHECK(block_id IS NULL OR plantation_id IS NOT NULL),
    FOREIGN KEY(farm_id,employee_id) REFERENCES employees(farm_id,id),
    FOREIGN KEY(farm_id,task_id) REFERENCES tasks(farm_id,id),
    FOREIGN KEY(farm_id,plantation_id) REFERENCES plantations(farm_id,id),
    FOREIGN KEY(farm_id,plantation_id,block_id) REFERENCES plantation_blocks(farm_id,plantation_id,id),
    FOREIGN KEY(farm_id,assigned_by) REFERENCES users(farm_id,id)
);
CREATE INDEX work_assignments_calendar ON work_assignments(farm_id,work_date,id);

ALTER TABLE ledger_entries ADD UNIQUE(farm_id,employee_id,id);
CREATE TABLE payroll_runs (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    farm_id bigint NOT NULL REFERENCES farms,
    from_date date NOT NULL,
    to_date date NOT NULL CHECK(to_date>=from_date),
    request_key uuid NOT NULL,
    approved_by bigint NOT NULL,
    approved_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(farm_id,id), UNIQUE(farm_id,request_key),
    FOREIGN KEY(farm_id,approved_by) REFERENCES users(farm_id,id)
);
CREATE TABLE payroll_items (
    farm_id bigint NOT NULL,
    run_id bigint NOT NULL,
    employee_id bigint NOT NULL,
    entry_id bigint NOT NULL UNIQUE,
    FOREIGN KEY(farm_id,run_id) REFERENCES payroll_runs(farm_id,id),
    FOREIGN KEY(farm_id,employee_id,entry_id) REFERENCES ledger_entries(farm_id,employee_id,id)
);
CREATE INDEX payroll_items_run ON payroll_items(farm_id,run_id);
CREATE TRIGGER payroll_runs_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON payroll_runs
FOR EACH STATEMENT EXECUTE FUNCTION prevent_ledger_rewrite();
CREATE TRIGGER payroll_items_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON payroll_items
FOR EACH STATEMENT EXECUTE FUNCTION prevent_ledger_rewrite();
