package com.agriledger.audit;

import com.agriledger.security.Actor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class Audit {
    private final JdbcTemplate db;
    public Audit(JdbcTemplate db) { this.db = db; }

    public void record(Actor actor, String action, long entity, String reason, Object before, Object after) {
        db.update("""
                INSERT INTO audit_logs(farm_id,user_id,action,entity_id,reason,previous_values,updated_values)
                VALUES (?,?,?,?,?,?,?)
                """, actor.farm(), actor.id(), action, entity, reason, String.valueOf(before), String.valueOf(after));
    }
}
