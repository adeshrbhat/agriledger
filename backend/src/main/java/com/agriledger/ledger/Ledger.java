package com.agriledger.ledger;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.business.LabourPosting;
import com.agriledger.common.*;
import com.agriledger.employee.EmployeeRepository;
import com.agriledger.farm.FarmClock;
import com.agriledger.security.Actor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@Service
public class Ledger {
    private final Database db;
    private final LabourPosting labour;

    public Ledger(Database db,LabourPosting labour) { this.db = db; this.labour=labour; }

    public void append(Actor actor, long employee, LocalDate date, String kind, BigDecimal amount,
                       Long session, Long payment, String reason) {
        long entry=db.sql.queryForObject("""
                INSERT INTO ledger_entries(farm_id,employee_id,entry_date,kind,amount,session_id,payment_id,reason,recorded_by)
                VALUES (?,?,?,?,?,?,?,?,?) RETURNING id
                """,Long.class,actor.farm(),employee,date,kind,amount,session,payment,reason,actor.id());
        labour.mirror(actor,entry,employee,date,kind,amount,payment);
    }

    public boolean appendAdjustment(Actor actor, long employee, LocalDate date, BigDecimal amount,
                                    String reason, boolean opening, UUID key) {
        String kind = opening ? "OPENING" : "ADJUSTMENT";
        String hash = fingerprint(List.of(date,kind,amount.setScale(2),reason));
        var existing = db.rows("""
                SELECT request_hash FROM ledger_entries WHERE farm_id=? AND employee_id=? AND request_key=?
                """,actor.farm(),employee,key);
        if (!existing.isEmpty()) {
            if (!hash.equals(existing.getFirst().get("request_hash")))
                throw DomainError.conflict("This adjustment key was already used for a different request.");
            return false;
        }
        long entry=db.sql.queryForObject("""
                INSERT INTO ledger_entries(farm_id,employee_id,entry_date,kind,amount,reason,recorded_by,request_key,request_hash)
                VALUES (?,?,?,?,?,?,?,?,?) RETURNING id
                """,Long.class,actor.farm(),employee,date,kind,amount,reason,actor.id(),key,hash);
        labour.mirror(actor,entry,employee,date,kind,amount,null);
        return true;
    }

    public Map<String,Object> totals(Actor actor, long employee) {
        if (!Boolean.TRUE.equals(db.sql.queryForObject("SELECT EXISTS(SELECT 1 FROM employees WHERE farm_id=? AND id=?)",
                Boolean.class,actor.farm(),employee))) throw DomainError.missing("Employee not found.");
        return db.one("""
                SELECT coalesce(sum(amount),0) AS balance,
                    coalesce(sum(amount) FILTER (WHERE kind IN ('WAGE','CORRECTION')),0) AS earned,
                    -coalesce(sum(amount) FILTER (WHERE kind IN ('PAYMENT','REVERSAL')),0) AS paid,
                    coalesce(sum(amount) FILTER (WHERE kind IN ('OPENING','ADJUSTMENT')),0) AS other,
                    coalesce((SELECT sum(p.advance_amount) FROM payments p WHERE p.farm_id=? AND p.employee_id=?
                      AND NOT EXISTS (SELECT 1 FROM ledger_entries r WHERE r.payment_id=p.id AND r.kind='REVERSAL')),0) AS advance_paid
                FROM ledger_entries WHERE farm_id=? AND employee_id=?
                """,actor.farm(),employee,actor.farm(),employee);
    }

    public BigDecimal availableOn(Actor actor, long employee, LocalDate date) {
        return availableOn(actor,employee,date,0);
    }

    public BigDecimal availableOn(Actor actor, long employee, LocalDate date, long excludedPayment) {
        return db.sql.queryForObject("""
                WITH daily AS (
                    SELECT entry_date,sum(amount) AS net FROM ledger_entries
                    WHERE farm_id=? AND employee_id=? AND payment_id IS DISTINCT FROM ? GROUP BY entry_date
                ), dated AS (
                    SELECT entry_date,net FROM daily UNION ALL SELECT cast(? AS date),0
                ), running AS (
                    SELECT entry_date,sum(sum(net)) OVER (ORDER BY entry_date) AS balance FROM dated GROUP BY entry_date
                )
                SELECT greatest(0,min(balance)) FROM running WHERE entry_date>=?
                """,BigDecimal.class,actor.farm(),employee,excludedPayment,date,date);
    }

    public List<Map<String,Object>> statement(Actor actor, long employee, LocalDate from, LocalDate to, int limit, int offset) {
        return db.rows("""
                SELECT * FROM (
                    SELECT id,entry_date,kind,amount,session_id,payment_id,reason,
                      sum(amount) OVER (ORDER BY entry_date,id) AS balance
                    FROM ledger_entries WHERE farm_id=? AND employee_id=?
                ) entries WHERE entry_date BETWEEN ? AND ? ORDER BY entry_date DESC,id DESC LIMIT ? OFFSET ?
                """,actor.farm(),employee,from,to,limit,offset);
    }
}

@RestController
@RequestMapping("/api/v1/employees/{employee}")
class LedgerApi {
    private final Ledger ledger;
    private final EmployeeRepository employees;
    private final FarmClock clock;
    private final Audit audit;

    LedgerApi(Ledger ledger, EmployeeRepository employees, FarmClock clock, Audit audit) {
        this.ledger = ledger;
        this.employees = employees;
        this.clock = clock;
        this.audit = audit;
    }

    record Adjustment(@NotNull LocalDate date, @NotNull @Digits(integer=12,fraction=2) BigDecimal amount,
                      @NotBlank @Size(max=500) String reason, boolean opening, @NotNull UUID requestKey) {}

    @GetMapping("/balance")
    public Map<String,Object> balance(@AuthenticationPrincipal Jwt jwt, @PathVariable long employee,
                                      @RequestParam(required=false) LocalDate date) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        var totals = new LinkedHashMap<>(ledger.totals(actor,employee));
        totals.put("available",ledger.availableOn(actor,employee,date == null ? clock.now(actor.farm()).toLocalDate() : date));
        return totals;
    }

    @GetMapping("/ledger")
    public List<Map<String,Object>> statement(@AuthenticationPrincipal Jwt jwt, @PathVariable long employee,
                                               @RequestParam(defaultValue="1900-01-01") LocalDate from,
                                               @RequestParam(defaultValue="9999-12-31") LocalDate to,
                                               @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        ledger.totals(actor,employee);
        return ledger.statement(actor,employee,from,to,size,offset(page,size));
    }

    @PostMapping("/ledger/adjustments")
    @Transactional
    public Map<String,Object> adjust(@AuthenticationPrincipal Jwt jwt, @PathVariable long employee,
                                      @Valid @RequestBody Adjustment request) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        if (request.amount().signum() == 0 || request.date().isAfter(clock.now(actor.farm()).toLocalDate()))
            throw DomainError.invalid("An adjustment requires a nonzero amount and a date no later than today.");
        employees.lock(employee,actor.farm());
        var before = ledger.totals(actor,employee);
        boolean written = ledger.appendAdjustment(actor,employee,request.date(),request.amount(),
                clean(request.reason()),request.opening(),request.requestKey());
        var after = ledger.totals(actor,employee);
        if (written) audit.record(actor,request.opening() ? "OPENING" : "ADJUSTMENT",employee,clean(request.reason()),before,after);
        return after;
    }
}
