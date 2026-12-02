package com.agriledger.attendance;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.business.Finance;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.agriledger.common.*;
import com.agriledger.employee.EmployeeRepository;
import com.agriledger.farm.FarmClock;
import com.agriledger.ledger.Ledger;
import com.agriledger.security.Actor;
import com.agriledger.wage.Wages;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Attendance {
    private final Database db;
    private final EmployeeRepository employees;
    private final FarmClock clock;
    private final Ledger ledger;
    private final Audit audit;
    private final Finance finance;

    public Attendance(Database db, EmployeeRepository employees, FarmClock clock, Ledger ledger, Audit audit, Finance finance) {
        this.db = db;
        this.employees = employees;
        this.clock = clock;
        this.ledger = ledger;
        this.audit = audit;
        this.finance=finance;
    }

    public record Session(@Positive long employeeId, @Positive long taskId, @NotNull LocalDate date,
                          @NotNull LocalTime start, @NotNull LocalTime end, @Min(0) @Max(1439) int breakMinutes,
                          @Size(max=500) String notes, @NotNull UUID requestKey,
                          @PositiveOrZero @Digits(integer=10,fraction=2) BigDecimal overrideRate,
                          @Size(max=500) String overrideReason,@Valid @JsonInclude(JsonInclude.Include.NON_NULL) Finance.Scope scope) {}
    public record Batch(@NotEmpty @Size(max=50) List<@Valid Session> sessions) {}
    public record ClockIn(@Positive long employeeId, @Positive long taskId, @Size(max=500) String notes,@Valid Finance.Scope scope) {}
    public record ClockOut(@Min(0) @Max(1439) int breakMinutes, LocalTime end, @Size(max=500) String reason) {}
    public record Correction(@NotNull LocalTime start, @NotNull LocalTime end,
                             @Min(0) @Max(1439) int breakMinutes, @NotBlank @Size(max=500) String reason,
                             LocalDate date, @Positive Long taskId, @Size(max=500) String notes) {}
    public enum Status { PRESENT, ABSENT, HALF_DAY, LEAVE }
    public record Day(@Positive long employeeId, @NotNull LocalDate date, @NotNull Status status) {}

    @GetMapping("/work-sessions")
    public List<Map<String,Object>> sessions(@AuthenticationPrincipal Jwt jwt,
                                            @RequestParam(required=false) Long employeeId,
                                            @RequestParam(defaultValue="1900-01-01") LocalDate from,
                                            @RequestParam(defaultValue="9999-12-31") LocalDate to,
                                            @RequestParam(defaultValue="0") int page,
                                            @RequestParam(defaultValue="50") int size) {
        var actor = Actor.from(jwt);
        if (from.isAfter(to)) throw DomainError.invalid("Invalid date range.");
        return db.rows("""
                SELECT s.id,s.employee_id,e.name AS employee,s.task_id,t.name AS task,t.kannada_name,
                    s.work_date,s.start_time,s.end_time,s.break_minutes,s.paid_minutes,s.notes,p.name AS plantation,b.name AS block
                """ + (actor.owner() ? ",s.hourly_rate,s.wages " : "") + """
                FROM work_sessions s JOIN employees e ON e.id=s.employee_id AND e.farm_id=s.farm_id
                JOIN tasks t ON t.id=s.task_id AND t.farm_id=s.farm_id
                LEFT JOIN plantations p ON p.farm_id=s.farm_id AND p.id=s.plantation_id
                LEFT JOIN plantation_blocks b ON b.farm_id=s.farm_id AND b.plantation_id=s.plantation_id AND b.id=s.block_id
                WHERE s.farm_id=? AND (cast(? AS bigint) IS NULL OR s.employee_id=?) AND s.work_date BETWEEN ? AND ?
                ORDER BY s.work_date DESC,s.start_time DESC,s.id DESC LIMIT ? OFFSET ?
                """,actor.farm(),employeeId,employeeId,from,to,size,offset(page,size));
    }

    @PostMapping({"/work-sessions","/attendance"})
    @Transactional
    public Map<String,Object> record(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Session input) {
        return record(Actor.from(jwt),input);
    }

    @PostMapping("/attendance/bulk")
    @Transactional
    public List<Map<String,Object>> batch(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Batch input) {
        var actor = Actor.from(jwt);
        input.sessions().stream().map(Session::employeeId).distinct().sorted()
                .forEach(id -> employees.lock(id,actor.farm()));
        return input.sessions().stream().map(session -> record(actor,session)).toList();
    }

    @GetMapping("/work-sessions/quote")
    public Map<String,Object> quote(@AuthenticationPrincipal Jwt jwt, @RequestParam long employeeId,
                                    @RequestParam long taskId, @RequestParam LocalDate date, @RequestParam LocalTime start,
                                    @RequestParam LocalTime end, @RequestParam(defaultValue="0") int breakMinutes,
                                    @RequestParam(required=false) @PositiveOrZero @Digits(integer=10,fraction=2) BigDecimal overrideRate) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        var minutes = Wages.paidMinutes(start,end,breakMinutes);
        var rate = overrideRate == null ? rate(actor,employeeId,taskId,date) : overrideRate;
        return Map.of("paid_minutes",minutes,"hourly_rate",rate,"wages",Wages.earned(minutes,rate));
    }

    @PostMapping("/work-sessions/clock-in")
    @Transactional
    public Map<String,Object> clockIn(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ClockIn input) {
        var actor = Actor.from(jwt);
        employees.lock(input.employeeId(),actor.farm());
        var stamp = clock.now(actor.farm()).truncatedTo(ChronoUnit.MINUTES);
        assertWorker(actor,input.employeeId(),stamp.toLocalDate());
        finance.validateScope(actor,input.scope());
        assertTask(actor,input.taskId());
        requireCompatibleStatus(actor,input.employeeId(),stamp.toLocalDate());
        checkOverlap(actor,input.employeeId(),stamp.toLocalDate(),stamp.toLocalTime(),null,0);
        var row = insert(actor,input.employeeId(),input.taskId(),stamp.toLocalDate(),stamp.toLocalTime(),
                null,0,null,null,null,input.notes(),null,null,input.scope());
        audit.record(actor,"CLOCK_IN",(long)row.get("id"),"","",row);
        return response(actor,row);
    }

    @PostMapping("/work-sessions/{id}/clock-out")
    @Transactional
    public Map<String,Object> clockOut(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                       @Valid @RequestBody ClockOut input) {
        var actor = Actor.from(jwt);
        long employee = (long) session(actor,id).get("employee_id");
        employees.lock(employee,actor.farm());
        var before = session(actor,id);
        if (before.get("end_time") != null) return response(actor,before);
        var date = (LocalDate)before.get("work_date");
        var now = clock.now(actor.farm()).truncatedTo(ChronoUnit.MINUTES);
        var end = input.end();
        if (end != null) {
            actor.requireOwner();
            if (clean(input.reason()).isEmpty()) throw DomainError.invalid("A manual clock-out requires a reason.");
        } else if (date.equals(now.toLocalDate())) {
            end = now.toLocalTime();
        } else {
            throw DomainError.conflict("An owner must close a session left open on an earlier date.");
        }
        if (date.atTime(end).isAfter(now)) throw DomainError.invalid("Clock-out cannot be in the future.");
        var start = (LocalTime)before.get("start_time");
        int minutes = Wages.paidMinutes(start,end,input.breakMinutes());
        checkOverlap(actor,employee,date,start,end,id);
        var rate = rate(actor,employee,(long)before.get("task_id"),date);
        var wages = Wages.earned(minutes,rate);
        var row = db.one("""
                UPDATE work_sessions SET end_time=?,break_minutes=?,paid_minutes=?,hourly_rate=?,wages=?
                WHERE farm_id=? AND id=? RETURNING *
                """,end,input.breakMinutes(),minutes,rate,wages,actor.farm(),id);
        ledger.append(actor,employee,date,"WAGE",wages,id,null,"");
        present(actor,employee,date);
        audit.record(actor,"CLOCK_OUT",id,clean(input.reason()),before,row);
        return response(actor,row);
    }

    @PostMapping("/work-sessions/{id}/corrections")
    @Transactional
    public Map<String,Object> correct(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                      @Valid @RequestBody Correction input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        long employee = (long)session(actor,id).get("employee_id");
        employees.lock(employee,actor.farm());
        var before = session(actor,id);
        if (before.get("end_time") == null) throw DomainError.conflict("Close the session before correcting it.");
        var previousDate = (LocalDate)before.get("work_date");
        long previousTask = (long) before.get("task_id");
        var date = input.date() == null ? previousDate : input.date();
        long task = input.taskId() == null ? previousTask : input.taskId();
        boolean moved = !date.equals(previousDate);
        if (moved) {
            if (date.isAfter(clock.now(actor.farm()).toLocalDate())) throw DomainError.invalid("Work date is in the future.");
            var joined = (LocalDate)db.one("SELECT joining_date FROM employees WHERE id=? AND farm_id=?",
                    employee,actor.farm()).get("joining_date");
            if (date.isBefore(joined)) throw DomainError.invalid("Work date cannot precede the employee's joining date.");
            requireCompatibleStatus(actor,employee,date);
        }
        if (task != previousTask) assertTask(actor,task);
        int minutes = Wages.paidMinutes(input.start(),input.end(),input.breakMinutes());
        checkOverlap(actor,employee,date,input.start(),input.end(),id);
        var hourlyRate = moved || task != previousTask ? rate(actor,employee,task,date) : money(before.get("hourly_rate"));
        var wages = Wages.earned(minutes,hourlyRate);
        var notes = input.notes() == null ? (String)before.get("notes") : clean(input.notes());
        var reason = clean(input.reason());
        if (!moved && task == previousTask && input.start().equals(before.get("start_time"))
                && input.end().equals(before.get("end_time")) && Objects.equals(input.breakMinutes(),before.get("break_minutes"))
                && notes.equals(before.get("notes"))) return response(actor,before);
        var row = db.one("""
                UPDATE work_sessions SET work_date=?,task_id=?,start_time=?,end_time=?,break_minutes=?,paid_minutes=?,hourly_rate=?,wages=?,notes=?
                WHERE farm_id=? AND id=? RETURNING *
                """,date,task,input.start(),input.end(),input.breakMinutes(),minutes,hourlyRate,wages,notes,actor.farm(),id);
        var previousWages = money(before.get("wages"));
        if (moved) {
            if (previousWages.signum() != 0) ledger.append(actor,employee,previousDate,"CORRECTION",previousWages.negate(),id,null,reason);
            if (wages.signum() != 0) ledger.append(actor,employee,date,"CORRECTION",wages,id,null,reason);
            db.sql.update("""
                    DELETE FROM attendance_records a WHERE a.farm_id=? AND a.employee_id=? AND a.work_date=? AND NOT a.manually_set
                    AND NOT EXISTS (SELECT 1 FROM work_sessions s WHERE s.farm_id=a.farm_id AND s.employee_id=a.employee_id
                      AND s.work_date=a.work_date AND s.end_time IS NOT NULL)
                    """,actor.farm(),employee,previousDate);
            present(actor,employee,date);
        } else {
            var delta = wages.subtract(previousWages);
            if (delta.signum() != 0) ledger.append(actor,employee,date,"CORRECTION",delta,id,null,reason);
        }
        audit.record(actor,"ATTENDANCE_CORRECTED",id,reason,before,row);
        return response(actor,row);
    }

    @GetMapping("/attendance")
    public List<Map<String,Object>> days(@AuthenticationPrincipal Jwt jwt,
                                         @RequestParam(required=false) LocalDate from,
                                         @RequestParam(required=false) LocalDate to,
                                         @RequestParam(required=false) Long employeeId,
                                         @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="100") int size) {
        var actor = Actor.from(jwt);
        var today = clock.now(actor.farm()).toLocalDate();
        return db.rows("""
                SELECT a.employee_id,e.name AS employee,a.work_date,a.status
                FROM attendance_records a JOIN employees e ON e.id=a.employee_id AND e.farm_id=a.farm_id
                WHERE a.farm_id=? AND a.work_date BETWEEN ? AND ? AND (cast(? AS bigint) IS NULL OR a.employee_id=?)
                ORDER BY a.work_date DESC,e.name,e.id LIMIT ? OFFSET ?
                """,actor.farm(),from == null ? today : from,to == null ? today : to,employeeId,employeeId,size,offset(page,size));
    }

    @PutMapping("/attendance/status")
    @Transactional
    public Map<String,Object> status(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Day input) {
        var actor = Actor.from(jwt);
        employees.lock(input.employeeId(),actor.farm());
        assertWorker(actor,input.employeeId(),input.date());
        if (input.date().isAfter(clock.now(actor.farm()).toLocalDate())) throw DomainError.invalid("Attendance date is in the future.");
        if ((input.status() == Status.ABSENT || input.status() == Status.LEAVE) && Boolean.TRUE.equals(
                db.sql.queryForObject("SELECT EXISTS(SELECT 1 FROM work_sessions WHERE farm_id=? AND employee_id=? AND work_date=?)",
                        Boolean.class,actor.farm(),input.employeeId(),input.date())))
            throw DomainError.conflict("The employee has work sessions for this date.");
        var previous = db.sql.queryForList("SELECT status FROM attendance_records WHERE farm_id=? AND employee_id=? AND work_date=?",
                String.class,actor.farm(),input.employeeId(),input.date());
        var result = db.one("""
                INSERT INTO attendance_records(farm_id,employee_id,work_date,status) VALUES (?,?,?,?)
                ON CONFLICT (farm_id,employee_id,work_date) DO UPDATE SET status=EXCLUDED.status,manually_set=true
                RETURNING employee_id,work_date,status
                """,actor.farm(),input.employeeId(),input.date(),input.status().name());
        audit.record(actor,"ATTENDANCE_STATUS",input.employeeId(),"",previous,result);
        return result;
    }

    private Map<String,Object> record(Actor actor, Session input) {
        if (input.overrideRate() != null) {
            actor.requireOwner();
            if (clean(input.overrideReason()).isEmpty()) throw DomainError.invalid("A rate override requires a reason.");
        }
        employees.lock(input.employeeId(),actor.farm());
        String hash = fingerprint(input);
        var prior = db.rows("SELECT * FROM work_sessions WHERE farm_id=? AND employee_id=? AND request_key=?",
                actor.farm(),input.employeeId(),input.requestKey());
        if (!prior.isEmpty()) {
            var row = prior.getFirst();
            if (!hash.equals(row.get("request_hash"))) throw DomainError.conflict("This attendance key was already used.");
            return response(actor,row);
        }
        if (input.date().isAfter(clock.now(actor.farm()).toLocalDate())) throw DomainError.invalid("Work date is in the future.");
        assertWorker(actor,input.employeeId(),input.date());
        finance.validateScope(actor,input.scope());
        assertTask(actor,input.taskId());
        requireCompatibleStatus(actor,input.employeeId(),input.date());
        int minutes = Wages.paidMinutes(input.start(),input.end(),input.breakMinutes());
        checkOverlap(actor,input.employeeId(),input.date(),input.start(),input.end(),0);
        var rate = input.overrideRate() == null ? rate(actor,input.employeeId(),input.taskId(),input.date()) : input.overrideRate();
        var wages = Wages.earned(minutes,rate);
        var row = insert(actor,input.employeeId(),input.taskId(),input.date(),input.start(),input.end(),input.breakMinutes(),
                minutes,rate,wages,input.notes(),input.requestKey(),hash,input.scope());
        long id = (long)row.get("id");
        ledger.append(actor,input.employeeId(),input.date(),"WAGE",wages,id,null,"");
        present(actor,input.employeeId(),input.date());
        audit.record(actor,"ATTENDANCE_RECORDED",id,clean(input.overrideReason()),"",row);
        return response(actor,row);
    }

    private Map<String,Object> insert(Actor actor, long employee, long task, LocalDate date, LocalTime start,
                                      LocalTime end, int unpaid, Integer paid, BigDecimal rate, BigDecimal wages,
                                      String notes, UUID key, String hash, Finance.Scope scope) {
        return db.one("""
                INSERT INTO work_sessions(farm_id,employee_id,task_id,work_date,start_time,end_time,break_minutes,
                    paid_minutes,hourly_rate,wages,notes,request_key,request_hash,plantation_id,block_id)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) RETURNING *
                """,actor.farm(),employee,task,date,start,end,unpaid,paid,rate,wages,clean(notes),key,hash,
                scope==null?null:scope.plantationId(),scope==null?null:scope.blockId());
    }

    private Map<String,Object> session(Actor actor,long id) {
        return db.one("SELECT * FROM work_sessions WHERE farm_id=? AND id=?",actor.farm(),id);
    }

    private Map<String,Object> response(Actor actor, Map<String,Object> row) {
        var result = new LinkedHashMap<>(row);
        result.keySet().removeAll(Set.of("farm_id","request_key","request_hash"));
        if (!actor.owner()) result.keySet().removeAll(Set.of("hourly_rate","wages"));
        return result;
    }

    private void assertWorker(Actor actor, long employee, LocalDate date) {
        var row = db.one("SELECT active,joining_date FROM employees WHERE farm_id=? AND id=?",actor.farm(),employee);
        LocalDate joined = (LocalDate)row.get("joining_date");
        if (!Boolean.TRUE.equals(row.get("active")) || date.isBefore(joined))
            throw DomainError.conflict("The employee must be active and the work date must follow their joining date.");
    }

    private void assertTask(Actor actor,long task) {
        if (!Boolean.TRUE.equals(db.one("SELECT active FROM tasks WHERE farm_id=? AND id=?",actor.farm(),task).get("active")))
            throw DomainError.conflict("Choose an active task.");
    }

    private BigDecimal rate(Actor actor, long employee, long task, LocalDate date) {
        var row = db.one("""
                SELECT coalesce(
                    (SELECT rate FROM wage_rate_history WHERE farm_id=e.farm_id AND employee_id=e.id AND task_id=t.id
                     AND effective_date<=? ORDER BY effective_date DESC LIMIT 1),
                    (SELECT rate FROM wage_rate_history WHERE farm_id=e.farm_id AND employee_id IS NULL AND task_id=t.id
                     AND effective_date<=? ORDER BY effective_date DESC LIMIT 1),
                    (SELECT rate FROM wage_rate_history WHERE farm_id=e.farm_id AND employee_id=e.id AND task_id IS NULL
                     AND effective_date<=? ORDER BY effective_date DESC LIMIT 1), e.default_rate) AS rate
                FROM employees e JOIN tasks t ON t.farm_id=e.farm_id
                WHERE e.farm_id=? AND e.id=? AND t.id=?
                """,date,date,date,actor.farm(),employee,task);
        return money(row.get("rate"));
    }

    private void checkOverlap(Actor actor,long employee,LocalDate date,LocalTime start,LocalTime end,long excluded) {
        if (Boolean.TRUE.equals(db.sql.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM work_sessions WHERE farm_id=? AND employee_id=? AND work_date=? AND id<>?
                    AND start_time<coalesce(cast(? AS time),time '24:00')
                    AND coalesce(end_time,time '24:00')>?)
                """,Boolean.class,actor.farm(),employee,date,excluded,end,start)))
            throw DomainError.conflict("This worker already has a session that overlaps these times.");
    }

    private void requireCompatibleStatus(Actor actor,long employee,LocalDate date) {
        if (Boolean.TRUE.equals(db.sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM attendance_records WHERE farm_id=? AND employee_id=? AND work_date=?
                AND status IN ('ABSENT','LEAVE'))
                """,Boolean.class,actor.farm(),employee,date)))
            throw DomainError.conflict("Change the employee's absence or leave status before entering work.");
    }

    private void present(Actor actor,long employee,LocalDate date) {
        db.sql.update("""
                INSERT INTO attendance_records(farm_id,employee_id,work_date,status,manually_set)
                VALUES (?,?,?,'PRESENT',false) ON CONFLICT DO NOTHING
                """,actor.farm(),employee,date);
    }
}
