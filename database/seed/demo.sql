\set ON_ERROR_STOP on
BEGIN;
DO $seed$
DECLARE
    owner_id bigint;
    general_id bigint;
    irrigation_id bigint;
    harvest_id bigint;
    worker_id bigint;
    category_id bigint;
    session_id bigint;
    payment_id bigint;
    work_day date;
    demo_today date := (now() AT TIME ZONE 'Asia/Kolkata')::date;
    rate numeric(12,2);
    wages numeric(14,2);
    paid numeric(14,2);
    payment_method varchar(15);
    worker_name text;
    worker_names text[] := ARRAY['Ramesh','Lakshmi','Prakash','Geetha','Suresh','Kavya','Manjunath','Asha',
        'Shankar','Nandini','Umesh','Savitha','Ganesh','Meena','Mahesh'];
    idx integer := 0;
BEGIN
    SELECT id INTO STRICT owner_id FROM users WHERE username='owner' AND farm_id=1;
    PERFORM 1 FROM farms WHERE id=1 FOR UPDATE;
    IF EXISTS (SELECT 1 FROM audit_logs WHERE farm_id=1 AND action='DEMO_SEEDED') THEN
        RAISE NOTICE 'Synthetic demonstration data has already been loaded.';
        RETURN;
    END IF;

    INSERT INTO tasks(farm_id,name,kannada_name,description) VALUES
        (1,'Demo · Maintenance','ನಿರ್ವಹಣೆ','Synthetic demonstration category')
        RETURNING id INTO general_id;
    INSERT INTO tasks(farm_id,name,kannada_name,description,default_rate) VALUES
        (1,'Demo · Irrigation','ನೀರಾವರಿ','Synthetic demonstration category',70)
        RETURNING id INTO irrigation_id;
    INSERT INTO tasks(farm_id,name,kannada_name,description,default_rate) VALUES
        (1,'Demo · Harvesting','ಕೊಯ್ಲು','Synthetic demonstration category',120)
        RETURNING id INTO harvest_id;
    INSERT INTO wage_rate_history(farm_id,task_id,effective_date,rate) VALUES
        (1,general_id,date '1900-01-01',NULL),(1,irrigation_id,date '1900-01-01',70),(1,harvest_id,date '1900-01-01',120);

    FOREACH worker_name IN ARRAY worker_names LOOP
        idx := idx+1;
        rate := 60 + (idx % 4)*5;
        INSERT INTO employees(farm_id,name,joining_date,default_rate,notes)
            VALUES (1,worker_name || ' (Demo)',demo_today-60,rate,'Synthetic demonstration worker')
            RETURNING id INTO worker_id;
        INSERT INTO wage_rate_history (farm_id,employee_id,effective_date,rate) VALUES (1,worker_id,demo_today-60,rate);
        IF idx=1 THEN
            INSERT INTO wage_rate_history (farm_id,employee_id,task_id,effective_date,rate)
                VALUES (1,worker_id,irrigation_id,demo_today-60,80);
        END IF;

        FOR day_back IN 0..8 LOOP
            work_day := demo_today-day_back;
            IF (idx+day_back) % 6 = 0 THEN
                INSERT INTO attendance_records(farm_id,employee_id,work_date,status) VALUES(1,worker_id,work_day,'ABSENT');
                CONTINUE;
            END IF;
            category_id := (ARRAY[general_id,irrigation_id,harvest_id])[1+((idx+day_back) % 3)];
            SELECT coalesce(
                (SELECT h.rate FROM wage_rate_history h WHERE h.farm_id=1 AND h.employee_id=worker_id AND h.task_id=category_id),
                t.default_rate,e.default_rate) INTO rate FROM tasks t CROSS JOIN employees e
                WHERE t.id=category_id AND e.id=worker_id;
            wages := rate*4;
            INSERT INTO work_sessions(farm_id,employee_id,task_id,work_date,start_time,end_time,break_minutes,
                paid_minutes,hourly_rate,wages,notes) VALUES (1,worker_id,category_id,work_day,time '07:00',time '11:15',15,240,rate,wages,'Synthetic session')
                RETURNING id INTO session_id;
            INSERT INTO attendance_records(farm_id,employee_id,work_date,status,manually_set) VALUES (1,worker_id,work_day,'PRESENT',false);
            INSERT INTO ledger_entries(farm_id,employee_id,entry_date,kind,amount,session_id,recorded_by)
                VALUES (1,worker_id,work_day,'WAGE',wages,session_id,owner_id);
        END LOOP;
        IF idx % 2 = 0 THEN
            paid := 200+idx*15;
            payment_method := CASE WHEN idx % 4 = 0 THEN 'UPI' ELSE 'CASH' END;
            INSERT INTO payments(farm_id,employee_id,amount,advance_amount,method,payment_date,reference,
                notes,recorded_by,request_key,request_hash)
                VALUES (1,worker_id,paid,0,payment_method,demo_today-(idx%3),'DEMO-'||idx,
                    'Synthetic payment',owner_id,gen_random_uuid(),'seed')
                RETURNING id INTO payment_id;
            INSERT INTO ledger_entries(farm_id,employee_id,entry_date,kind,amount,payment_id,recorded_by)
                VALUES (1,worker_id,demo_today-(idx%3),'PAYMENT',-paid,payment_id,owner_id);
        END IF;
    END LOOP;
    INSERT INTO business_journals(farm_id,posted_on,kind,description,source_key,recorded_by,employee_id,created_at)
    SELECT l.farm_id,l.entry_date,'WORKER_'||l.kind,'Worker ledger #'||l.id,'worker-ledger:'||l.id,
           l.recorded_by,l.employee_id,l.created_at
    FROM ledger_entries l JOIN employees e ON e.farm_id=l.farm_id AND e.id=l.employee_id
    WHERE e.farm_id=1 AND e.notes='Synthetic demonstration worker' AND l.amount<>0
    ON CONFLICT (farm_id,source_key) DO NOTHING;

    INSERT INTO business_lines(farm_id,journal_id,account_id,amount)
    SELECT l.farm_id,j.id,a.id,line.amount
    FROM ledger_entries l JOIN business_journals j ON j.farm_id=l.farm_id AND j.source_key='worker-ledger:'||l.id
    CROSS JOIN LATERAL (VALUES ('WAGES_PAYABLE',-l.amount),
        (CASE WHEN l.kind='PAYMENT' THEN 'LABOUR_CLEARING' ELSE 'LABOUR' END,l.amount)) AS line(code,amount)
    JOIN business_accounts a ON a.farm_id=l.farm_id AND a.code=line.code
    WHERE l.farm_id=1 AND NOT EXISTS (SELECT 1 FROM business_lines b WHERE b.farm_id=j.farm_id AND b.journal_id=j.id);

    INSERT INTO audit_logs(farm_id,user_id,action,entity_id,reason)
        VALUES (1,owner_id,'DEMO_SEEDED',1,'Added 15 fictional workers and synthetic ledger data');
END
$seed$;
COMMIT;
