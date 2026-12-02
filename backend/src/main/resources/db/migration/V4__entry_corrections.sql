ALTER TABLE attendance_records ADD COLUMN manually_set boolean NOT NULL DEFAULT true;

UPDATE attendance_records a SET manually_set=false
WHERE a.status='PRESENT'
  AND EXISTS (SELECT 1 FROM work_sessions s WHERE s.farm_id=a.farm_id AND s.employee_id=a.employee_id
    AND s.work_date=a.work_date AND s.end_time IS NOT NULL)
  AND NOT EXISTS (SELECT 1 FROM audit_logs l WHERE l.farm_id=a.farm_id AND l.entity_id=a.employee_id
    AND l.action='ATTENDANCE_STATUS' AND strpos(l.updated_values, 'work_date=' || a.work_date || ',')>0);

ALTER TABLE payments ADD COLUMN corrects_payment_id bigint UNIQUE;
ALTER TABLE payments ADD CHECK (corrects_payment_id < id);
ALTER TABLE payments ADD FOREIGN KEY (farm_id,corrects_payment_id,employee_id) REFERENCES payments(farm_id,id,employee_id);
