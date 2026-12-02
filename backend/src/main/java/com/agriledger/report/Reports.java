package com.agriledger.report;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.common.*;
import com.agriledger.farm.FarmClock;
import com.agriledger.ledger.Ledger;
import com.agriledger.security.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Reports {
    private final Database db;
    private final FarmClock clock;
    private final Audit audit;
    private final Ledger ledger;

    public Reports(Database db,FarmClock clock,Audit audit,Ledger ledger) {
        this.db = db;
        this.clock = clock;
        this.audit = audit;
        this.ledger = ledger;
    }

    @GetMapping("/dashboard/summary")
    public Map<String,Object> dashboard(@AuthenticationPrincipal Jwt jwt) {
        var actor = Actor.from(jwt);
        var today = clock.now(actor.farm()).toLocalDate();
        var counts = db.one("""
                SELECT (SELECT count(*) FROM employees WHERE farm_id=? AND active) AS active_employees,
                    (SELECT count(*) FROM attendance_records WHERE farm_id=? AND work_date=? AND status IN ('PRESENT','HALF_DAY')) AS present,
                    (SELECT count(*) FROM attendance_records WHERE farm_id=? AND work_date=? AND status='ABSENT') AS absent,
                    (SELECT count(*) FROM work_sessions WHERE farm_id=? AND end_time IS NULL) AS open_sessions,
                    (SELECT coalesce(sum(paid_minutes),0) FROM work_sessions WHERE farm_id=? AND work_date=?) AS paid_minutes
                """,actor.farm(),actor.farm(),today,actor.farm(),today,actor.farm(),actor.farm(),today);
        var result = new LinkedHashMap<>(counts);
        result.put("today",today);
        result.put("attendance",attendanceTrend(actor,today.minusDays(6),today));
        if (actor.owner()) {
            result.putAll(db.one("""
                    WITH balances AS (SELECT sum(amount) AS balance FROM ledger_entries WHERE farm_id=? GROUP BY employee_id)
                    SELECT coalesce((SELECT sum(balance) FROM balances WHERE balance>0),0) AS outstanding,
                        -coalesce((SELECT sum(balance) FROM balances WHERE balance<0),0) AS advances,
                        coalesce(sum(amount) FILTER(WHERE entry_date=? AND kind IN ('WAGE','CORRECTION')),0) AS today_earned,
                        coalesce(sum(amount) FILTER(WHERE entry_date>=? AND kind IN ('WAGE','CORRECTION')),0) AS month_earned,
                        -coalesce(sum(amount) FILTER(WHERE entry_date>=? AND kind IN ('PAYMENT','REVERSAL')),0) AS month_paid
                    FROM ledger_entries WHERE farm_id=?
                    """,actor.farm(),today,today.withDayOfMonth(1),today.withDayOfMonth(1),actor.farm()));
            result.put("expenses",expenseTrend(actor,today.minusDays(6),today));
            result.put("task_expenses",taskExpenses(actor,today.withDayOfMonth(1),today));
            result.put("recent_payments",db.rows("""
                    SELECT p.id,e.name AS employee,p.amount,p.method,p.payment_date FROM payments p
                    JOIN employees e ON e.farm_id=p.farm_id AND e.id=p.employee_id
                    WHERE p.farm_id=? AND NOT EXISTS (
                        SELECT 1 FROM ledger_entries l WHERE l.payment_id=p.id AND l.kind='REVERSAL')
                    ORDER BY p.created_at DESC,p.id DESC LIMIT 5
                    """,actor.farm()));
        }
        result.put("recent_attendance",db.rows("""
                SELECT e.name AS employee,t.name AS task,s.work_date,s.paid_minutes FROM work_sessions s
                JOIN employees e ON e.farm_id=s.farm_id AND e.id=s.employee_id
                JOIN tasks t ON t.farm_id=s.farm_id AND t.id=s.task_id
                WHERE s.farm_id=? ORDER BY s.created_at DESC,s.id DESC LIMIT 5
                """,actor.farm()));
        return result;
    }

    @GetMapping("/dashboard/attendance")
    public List<Map<String,Object>> attendance(@AuthenticationPrincipal Jwt jwt,
                                               @RequestParam(required=false) LocalDate from,
                                               @RequestParam(required=false) LocalDate to) {
        var actor = Actor.from(jwt);
        var today = clock.now(actor.farm()).toLocalDate();
        from = from == null ? today.minusDays(6) : from;
        to = to == null ? today : to;
        if (from.isAfter(to) || from.plusDays(366).isBefore(to)) throw DomainError.invalid("Choose at most 367 days.");
        return attendanceTrend(actor,from,to);
    }

    @GetMapping("/dashboard/expenses")
    public List<Map<String,Object>> expenses(@AuthenticationPrincipal Jwt jwt) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        var today = clock.now(actor.farm()).toLocalDate();
        return expenseTrend(actor,today.minusDays(6),today);
    }

    public List<Map<String,Object>> attendanceTrend(Actor actor,LocalDate from,LocalDate to) {
        return db.rows("""
                SELECT d.day::date AS date,count(a.employee_id) FILTER (WHERE a.status IN ('PRESENT','HALF_DAY')) AS workers
                FROM generate_series(cast(? AS date),cast(? AS date),interval '1 day') d(day)
                LEFT JOIN attendance_records a ON a.work_date=d.day::date AND a.farm_id=? GROUP BY d.day ORDER BY d.day
                """,from,to,actor.farm());
    }

    public List<Map<String,Object>> expenseTrend(Actor actor,LocalDate from,LocalDate to) {
        return db.rows("""
                SELECT d.day::date AS date,
                    coalesce(sum(l.amount) FILTER (WHERE kind IN ('WAGE','CORRECTION')),0) AS wages,
                    -coalesce(sum(l.amount) FILTER (WHERE kind IN ('PAYMENT','REVERSAL')),0) AS payments
                FROM generate_series(cast(? AS date),cast(? AS date),interval '1 day') d(day)
                LEFT JOIN ledger_entries l ON l.entry_date=d.day::date AND l.farm_id=? GROUP BY d.day ORDER BY d.day
                """,from,to,actor.farm());
    }

    public List<Map<String,Object>> taskExpenses(Actor actor,LocalDate from,LocalDate to) {
        return db.rows("""
                SELECT t.name AS task,t.kannada_name,sum(s.paid_minutes) AS minutes,sum(s.wages) AS wages
                FROM work_sessions s JOIN tasks t ON s.farm_id=t.farm_id AND s.task_id=t.id
                WHERE s.farm_id=? AND s.work_date BETWEEN ? AND ? AND s.end_time IS NOT NULL
                GROUP BY t.id,t.name,t.kannada_name ORDER BY wages DESC,t.id
                """,actor.farm(),from,to);
    }

    @GetMapping("/reports/employee/{id}")
    public Map<String,Object> workerStats(@AuthenticationPrincipal Jwt jwt,@PathVariable long id) {
        var actor = Actor.from(jwt);
        db.one("SELECT id FROM employees WHERE farm_id=? AND id=?",actor.farm(),id);
        return db.one("""
                SELECT count(distinct work_date) AS working_days,count(*) AS sessions,
                  coalesce(sum(paid_minutes),0) AS paid_minutes
                FROM work_sessions WHERE farm_id=? AND employee_id=? AND end_time IS NOT NULL
                """,actor.farm(),id);
    }

    @GetMapping("/reports/{report}")
    public Object report(@AuthenticationPrincipal Jwt jwt,@PathVariable String report,
                         @RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,
                         @RequestParam(defaultValue="json") String format,@RequestParam(defaultValue="0") int page,
                         @RequestParam(defaultValue="50") int size) {
        var actor = Actor.from(jwt);
        if (!report.equals("attendance")) actor.requireOwner();
        var today = clock.now(actor.farm()).toLocalDate();
        from = from == null ? today.withDayOfMonth(1) : from;
        to = to == null ? today : to;
        if (to.isBefore(from) || java.time.temporal.ChronoUnit.DAYS.between(from,to)>366)
            throw DomainError.invalid("Choose a date range of at most 367 days.");
        if (!Set.of("json","csv").contains(format)) throw DomainError.invalid("Choose json or csv.");
        int skip = offset(page,size);
        int limit = format.equals("csv") ? 10001 : size;
        List<Map<String,Object>> rows = switch (report) {
            case "attendance" -> db.rows("""
                    SELECT a.work_date,e.name AS employee,a.status,
                        coalesce((SELECT sum(s.paid_minutes) FROM work_sessions s
                          WHERE s.farm_id=a.farm_id AND s.employee_id=a.employee_id AND s.work_date=a.work_date),0) AS minutes
                    FROM attendance_records a JOIN employees e ON e.farm_id=a.farm_id AND e.id=a.employee_id
                    WHERE a.farm_id=? AND a.work_date BETWEEN ? AND ? ORDER BY a.work_date DESC,e.name,e.id LIMIT ? OFFSET ?
                    """,actor.farm(),from,to,limit,skip);
            case "wages" -> db.rows("""
                    SELECT e.name AS employee,coalesce(sum(l.amount),0) AS wages FROM employees e
                    LEFT JOIN ledger_entries l ON l.farm_id=e.farm_id AND l.employee_id=e.id
                      AND l.entry_date BETWEEN ? AND ? AND l.kind IN ('WAGE','CORRECTION')
                    WHERE e.farm_id=? GROUP BY e.id,e.name ORDER BY wages DESC,e.id LIMIT ? OFFSET ?
                    """,from,to,actor.farm(),limit,skip);
            case "payments" -> db.rows("""
                    SELECT e.name AS employee,p.payment_date,p.method,p.amount,p.advance_amount,p.reference,
                      EXISTS(SELECT 1 FROM ledger_entries l WHERE l.payment_id=p.id AND l.kind='REVERSAL') AS reversed
                    FROM payments p JOIN employees e ON e.farm_id=p.farm_id AND e.id=p.employee_id
                    WHERE p.farm_id=? AND p.payment_date BETWEEN ? AND ?
                    ORDER BY p.payment_date DESC,p.id DESC LIMIT ? OFFSET ?
                    """,actor.farm(),from,to,limit,skip);
            case "outstanding-balances" -> db.rows("""
                    SELECT e.id,e.name AS employee,e.active,coalesce(sum(l.amount),0) AS balance FROM employees e
                    LEFT JOIN ledger_entries l ON l.farm_id=e.farm_id AND l.employee_id=e.id AND l.entry_date<=?
                    WHERE e.farm_id=? GROUP BY e.id,e.name,e.active ORDER BY balance DESC,e.id LIMIT ? OFFSET ?
                    """,to,actor.farm(),limit,skip);
            case "task-costs" -> taskExpenses(actor,from,to);
            case "expenses" -> expenseTrend(actor,from,to);
            default -> throw DomainError.missing("Report not found.");
        };
        if (format.equals("json")) return rows;
        if (rows.size()>10000) throw DomainError.invalid("Shorten the export date range to at most 10,000 records.");
        return csv(report,rows);
    }

    @GetMapping("/reports/employee/{id}/statement")
    public ResponseEntity<String> statement(@AuthenticationPrincipal Jwt jwt,@PathVariable long id) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        ledger.totals(actor,id);
        var rows = ledger.statement(actor,id,LocalDate.of(1900,1,1),LocalDate.of(9999,12,31),10001,0);
        if (rows.size()>10000) throw DomainError.invalid("This statement is too large for a single export.");
        return csv("employee-" + id + "-statement",rows);
    }

    private static ResponseEntity<String> csv(String name,List<Map<String,Object>> rows) {
        var csv = new StringBuilder("\ufeff");
        if (!rows.isEmpty()) {
            csv.append(String.join(",",rows.getFirst().keySet())).append("\r\n");
            for (var row : rows) csv.append(String.join(",",row.values().stream().map(Reports::cell).toList())).append("\r\n");
        }
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"" + name + ".csv\"").body(csv.toString());
    }

    static String cell(Object value) {
        String text = value == null ? "" : value.toString();
        if (value instanceof String && text.stripLeading().matches("(?s)^[=+@-].*")) text = "'" + text;
        return "\"" + text.replace("\"","\"\"") + "\"";
    }

    @GetMapping("/audit-logs")
    public List<Map<String,Object>> logs(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="0") int page,
                                         @RequestParam(defaultValue="50") int size) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        return db.rows("""
                SELECT a.id,u.username,a.action,a.entity_id,a.reason,a.previous_values,a.updated_values,a.created_at
                FROM audit_logs a JOIN users u ON u.farm_id=a.farm_id AND u.id=a.user_id
                WHERE a.farm_id=? ORDER BY a.id DESC LIMIT ? OFFSET ?
                """,actor.farm(),size,offset(page,size));
    }

    public record Settings(@NotBlank @Size(max=120) String name,@Size(max=160) String location) {}

    @GetMapping("/settings")
    public Map<String,Object> settings(@AuthenticationPrincipal Jwt jwt) {
        return farm(Actor.from(jwt));
    }

    @PutMapping("/settings")
    @Transactional
    public Map<String,Object> settings(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Settings input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        var previous = farm(actor);
        db.sql.update("UPDATE farms SET name=?,location=? WHERE id=?",clean(input.name()),clean(input.location()),actor.farm());
        var current = farm(actor);
        audit.record(actor,"FARM_SETTINGS",actor.farm(),"",previous,current);
        return current;
    }

    private Map<String,Object> farm(Actor actor) {
        var result = db.one("SELECT name,location,timezone,currency FROM farms WHERE id=?",actor.farm());
        result.put("today",clock.now(actor.farm()).toLocalDate());
        return result;
    }
}
