package com.agriledger.business;

import com.agriledger.common.*;
import com.agriledger.farm.FarmClock;
import com.agriledger.security.Actor;
import java.time.LocalDate;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/business/overview")
public class BusinessOverview {
    private final Database db;
    private final FarmClock clock;
    public BusinessOverview(Database db,FarmClock clock) { this.db=db; this.clock=clock; }

    @GetMapping("/reminders")
    public Map<String,Object> reminders(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var today=clock.now(actor.farm()).toLocalDate();
        var stock=db.rows("""
                SELECT i.id,i.name,i.unit,i.reorder_level,coalesce(sum(m.quantity),0) AS quantity
                FROM stock_items i LEFT JOIN stock_moves m ON m.farm_id=i.farm_id AND m.item_id=i.id
                WHERE i.farm_id=? GROUP BY i.id HAVING coalesce(sum(m.quantity),0)<=i.reorder_level ORDER BY i.name,i.id LIMIT 50
                """,actor.farm());
        var invoices=db.rows("SELECT * FROM ("+Finance.INVOICES+") due WHERE outstanding>0 AND due_on<=? ORDER BY due_on,id LIMIT 50",
                actor.farm(),today);
        var service=db.rows("""
                SELECT a.id,a.name,s.next_service FROM plantation_assets a CROSS JOIN LATERAL (
                    SELECT next_service FROM asset_services s WHERE s.farm_id=a.farm_id AND s.asset_id=a.id
                    ORDER BY s.serviced_on DESC,s.id DESC LIMIT 1
                ) s WHERE a.farm_id=? AND s.next_service<=? ORDER BY s.next_service,a.id LIMIT 50
                """,actor.farm(),today);
        var wages=db.rows("""
                SELECT e.id,e.name,sum(l.amount) AS outstanding FROM employees e
                JOIN ledger_entries l ON l.farm_id=e.farm_id AND l.employee_id=e.id WHERE e.farm_id=?
                GROUP BY e.id HAVING sum(l.amount)>0 ORDER BY outstanding DESC,e.id LIMIT 50
                """,actor.farm());
        return Map.of("stock",stock,"invoices",invoices,"equipment",service,"wages",wages);
    }

    @GetMapping
    public Map<String,Object> overview(@AuthenticationPrincipal Jwt jwt,@RequestParam(required=false) LocalDate from,
                                       @RequestParam(required=false) LocalDate to) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var today=clock.now(actor.farm()).toLocalDate();
        from=from==null ? today.withDayOfMonth(1) : from;
        to=to==null ? today : to;
        if (from.isBefore(LocalDate.of(1900,1,1)) || from.isAfter(to) || to.isAfter(today))
            throw DomainError.invalid("Choose a valid reporting period through today.");
        var parameters=Map.of("farm",actor.farm(),"from",from,"to",to);
        var result=new LinkedHashMap<>(db.namedRows("""
                WITH totals AS (
                    SELECT -coalesce(sum(l.amount) FILTER(WHERE a.kind='INCOME' AND j.posted_on>=:from),0) AS income,
                        coalesce(sum(l.amount) FILTER(WHERE a.kind='COGS' AND j.posted_on>=:from),0) AS cogs,
                        coalesce(sum(l.amount) FILTER(WHERE a.kind='EXPENSE' AND j.posted_on>=:from),0) AS expenses,
                        coalesce(sum(l.amount) FILTER(WHERE a.kind='CASH'),0) AS cash,
                        coalesce(sum(l.amount) FILTER(WHERE a.kind='BANK'),0) AS bank,
                        coalesce(sum(l.amount) FILTER(WHERE a.kind='RECEIVABLE'),0) AS receivable,
                        -coalesce(sum(l.amount) FILTER(WHERE a.kind='PAYABLE'),0) AS payable,
                        -coalesce(sum(l.amount) FILTER(WHERE a.kind='LOAN'),0) AS loans
                    FROM business_journals j JOIN business_lines l ON l.farm_id=j.farm_id AND l.journal_id=j.id
                    JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id WHERE j.farm_id=:farm AND j.posted_on<=:to
                ) SELECT *,income-cogs AS gross,income-cogs-expenses AS profit,
                    CASE WHEN income<>0 THEN round((income-cogs-expenses)/income*100,2) END AS margin
                FROM totals
                """,parameters).getFirst());
        result.putAll(db.namedRows("""
                WITH current_stock AS (
                  SELECT i.id,i.reorder_level,coalesce(sum(m.quantity),0) AS quantity,coalesce(sum(m.value),0) AS value
                  FROM stock_items i LEFT JOIN (stock_moves m JOIN stock_operations s ON s.farm_id=m.farm_id AND s.id=m.operation_id AND s.posted_on<=:to)
                    ON m.farm_id=i.farm_id AND m.item_id=i.id WHERE i.farm_id=:farm GROUP BY i.id
                )
                SELECT count(*) AS items,coalesce(sum(value),0) AS stock_value,
                  count(*) FILTER(WHERE quantity<=reorder_level AND quantity>0) AS low_stock,
                  count(*) FILTER(WHERE quantity=0) AS out_of_stock FROM current_stock
                """,parameters).getFirst());
        result.put("trend",db.namedRows("""
                SELECT date_trunc('month',j.posted_on)::date AS month,
                  -coalesce(sum(l.amount) FILTER(WHERE a.kind='INCOME'),0) AS income,
                  coalesce(sum(l.amount) FILTER(WHERE a.kind IN ('EXPENSE','COGS')),0) AS expenses,
                  coalesce(sum(l.amount) FILTER(WHERE a.kind IN ('CASH','BANK')),0) AS cash_flow
                FROM business_journals j JOIN business_lines l ON l.farm_id=j.farm_id AND l.journal_id=j.id
                JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id
                WHERE j.farm_id=:farm AND j.posted_on BETWEEN :from AND :to
                GROUP BY 1 ORDER BY 1
                """,parameters));
        return result;
    }
}
