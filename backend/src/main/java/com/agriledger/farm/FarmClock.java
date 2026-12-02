package com.agriledger.farm;

import com.agriledger.common.Database;
import java.time.*;
import org.springframework.stereotype.Component;

@Component
public class FarmClock {
    private final Database db;
    public FarmClock(Database db) { this.db = db; }

    public LocalDateTime now(long farm) {
        String zone = db.sql.queryForObject("SELECT timezone FROM farms WHERE id=?",String.class,farm);
        return LocalDateTime.now(ZoneId.of(zone));
    }
}
