package com.agriledger.employee;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.common.*;
import com.agriledger.security.Actor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Catalog {
    private static final String EMPLOYEE_FIELDS = """
            id,'EMP-' || lpad(id::text,greatest(4,length(id::text)),'0') AS code,name,mobile,address,
            joining_date,active,notes,created_at,updated_at
            """;
    private static final String TASK_FIELDS = "id,name,kannada_name,description,active,created_at,updated_at";
    private final Database db;
    private final EmployeeRepository employees;
    private final Audit audit;

    public Catalog(Database db, EmployeeRepository employees, Audit audit) {
        this.db = db;
        this.employees = employees;
        this.audit = audit;
    }

    public record Worker(@NotBlank @Size(max=120) String name, @Size(max=24) String mobile,
                         @Size(max=300) String address, @NotNull LocalDate joiningDate,
                         @PositiveOrZero @Digits(integer=10,fraction=2) BigDecimal defaultRate,
                         @Size(max=500) String notes) {}
    public record Status(@NotNull Boolean active) {}
    public record Task(@NotBlank @Size(max=120) String name, @Size(max=120) String kannadaName,
                       @Size(max=500) String description,
                       @PositiveOrZero @Digits(integer=10,fraction=2) BigDecimal defaultRate, Boolean active) {}
    public record Rate(Long taskId, @NotNull LocalDate effectiveDate,
                       @PositiveOrZero @Digits(integer=10,fraction=2) BigDecimal rate) {}

    @GetMapping("/employees")
    public List<Map<String,Object>> list(@AuthenticationPrincipal Jwt jwt,
                                        @RequestParam(defaultValue="") @Size(max=120) String search,
                                        @RequestParam(required=false) Boolean active,
                                        @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        var actor = Actor.from(jwt);
        String financial = actor.owner() ? """
                , default_rate, coalesce((SELECT sum(amount) FROM ledger_entries l
                  WHERE l.farm_id=e.farm_id AND l.employee_id=e.id),0) AS balance
                """ : "";
        return db.rows("SELECT " + EMPLOYEE_FIELDS + financial + """
                 FROM employees e WHERE farm_id=? AND (cast(? AS boolean) IS NULL OR active=?)
                 AND (strpos(lower(name),lower(?))>0 OR strpos(lower('EMP-'||lpad(id::text,greatest(4,length(id::text)),'0')),lower(?))>0)
                 ORDER BY name,id LIMIT ? OFFSET ?
                """, actor.farm(),active,active,search,search,size,offset(page,size));
    }

    @GetMapping("/employees/{id}")
    public Map<String,Object> employee(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return employee(Actor.from(jwt),id);
    }

    @PostMapping("/employees")
    @Transactional
    public Map<String,Object> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Worker input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        if (input.defaultRate() == null) throw DomainError.invalid("Default hourly rate is required.");
        long id = db.sql.queryForObject("""
                INSERT INTO employees(farm_id,name,mobile,address,joining_date,default_rate,notes)
                VALUES (?,?,?,?,?,?,?) RETURNING id
                """, Long.class,actor.farm(),clean(input.name()),clean(input.mobile()),clean(input.address()),
                input.joiningDate(),input.defaultRate(),clean(input.notes()));
        insertRate(actor,id,null,input.joiningDate(),input.defaultRate());
        var result = employee(actor,id);
        audit.record(actor,"EMPLOYEE_CREATED",id,"","",result);
        return result;
    }

    @PutMapping("/employees/{id}")
    @Transactional
    public Map<String,Object> edit(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody Worker input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        employees.lock(id,actor.farm());
        var before = employee(actor,id);
        if (input.defaultRate() != null && input.defaultRate().compareTo(money(before.get("default_rate"))) != 0)
            throw DomainError.invalid("Use a dated wage rate to change the hourly rate.");
        if (Boolean.TRUE.equals(db.sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM work_sessions WHERE farm_id=? AND employee_id=? AND work_date<?)
                """,Boolean.class,actor.farm(),id,input.joiningDate())))
            throw DomainError.conflict("The joining date would follow existing sessions.");
        db.sql.update("""
                UPDATE employees SET name=?,mobile=?,address=?,joining_date=?,notes=?,updated_at=now()
                WHERE farm_id=? AND id=?
                """, clean(input.name()),clean(input.mobile()),clean(input.address()),input.joiningDate(),
                clean(input.notes()),actor.farm(),id);
        var after = employee(actor,id);
        audit.record(actor,"EMPLOYEE_UPDATED",id,"",before,after);
        return after;
    }

    @PatchMapping("/employees/{id}/status")
    @Transactional
    public Map<String,Object> status(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody Status input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        employees.lock(id,actor.farm());
        var before = employee(actor,id);
        db.sql.update("UPDATE employees SET active=?,updated_at=now() WHERE farm_id=? AND id=?",input.active(),actor.farm(),id);
        var after = employee(actor,id);
        audit.record(actor,"EMPLOYEE_STATUS",id,"",before.get("active"),after.get("active"));
        return after;
    }

    @GetMapping("/tasks")
    public List<Map<String,Object>> tasks(@AuthenticationPrincipal Jwt jwt,
                                         @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="100") int size) {
        var actor = Actor.from(jwt);
        return db.rows("SELECT " + TASK_FIELDS + (actor.owner() ? ",default_rate" : "") +
                " FROM tasks WHERE farm_id=? ORDER BY name,id LIMIT ? OFFSET ?", actor.farm(),size,offset(page,size));
    }

    @PostMapping("/tasks")
    @Transactional
    public Map<String,Object> createTask(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Task input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        long id = db.sql.queryForObject("""
                INSERT INTO tasks(farm_id,name,kannada_name,description,default_rate,active)
                VALUES (?,?,?,?,?,?) RETURNING id
                """, Long.class,actor.farm(),clean(input.name()),clean(input.kannadaName()),clean(input.description()),
                input.defaultRate(), !Boolean.FALSE.equals(input.active()));
        insertRate(actor,null,id,LocalDate.of(1900,1,1),input.defaultRate());
        var result = task(actor,id);
        audit.record(actor,"TASK_CREATED",id,"","",result);
        return result;
    }

    @PutMapping("/tasks/{id}")
    @Transactional
    public Map<String,Object> editTask(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody Task input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        var before = task(actor,id);
        if (input.defaultRate() != null && (before.get("default_rate") == null
                || input.defaultRate().compareTo(money(before.get("default_rate"))) != 0))
            throw DomainError.invalid("Use a dated task rate to change the hourly rate.");
        db.sql.update("""
                UPDATE tasks SET name=?,kannada_name=?,description=?,active=coalesce(?,active),updated_at=now()
                WHERE farm_id=? AND id=?
                """, clean(input.name()),clean(input.kannadaName()),clean(input.description()),input.active(),actor.farm(),id);
        var after = task(actor,id);
        audit.record(actor,"TASK_UPDATED",id,"",before,after);
        return after;
    }

    @GetMapping("/employees/{id}/wage-rates")
    public List<Map<String,Object>> employeeRates(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        employee(actor,id);
        return db.rows("""
                SELECT r.id,r.task_id,t.name AS task,r.effective_date,r.rate FROM wage_rate_history r
                LEFT JOIN tasks t ON t.farm_id=r.farm_id AND t.id=r.task_id
                WHERE r.farm_id=? AND r.employee_id=? ORDER BY r.effective_date DESC,r.id DESC
                """,actor.farm(),id);
    }

    @GetMapping("/tasks/{id}/wage-rates")
    public List<Map<String,Object>> taskRates(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        task(actor,id);
        return db.rows("""
                SELECT id,effective_date,rate FROM wage_rate_history WHERE farm_id=? AND task_id=? AND employee_id IS NULL
                ORDER BY effective_date DESC,id DESC
                """,actor.farm(),id);
    }

    @PostMapping("/employees/{id}/wage-rates")
    @Transactional
    public Map<String,Object> employeeRate(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody Rate input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        employees.lock(id,actor.farm());
        if (input.taskId() != null) task(actor,input.taskId());
        if (input.rate() == null) throw DomainError.invalid("Hourly rate is required.");
        return insertRate(actor,id,input.taskId(),input.effectiveDate(),input.rate());
    }

    @PostMapping("/tasks/{id}/wage-rates")
    @Transactional
    public Map<String,Object> taskRate(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody Rate input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        task(actor,id);
        return insertRate(actor,null,id,input.effectiveDate(),input.rate());
    }

    private Map<String,Object> insertRate(Actor actor, Long employee, Long task, LocalDate effective, BigDecimal rate) {
        var result = db.one("""
                INSERT INTO wage_rate_history(farm_id,employee_id,task_id,effective_date,rate)
                VALUES (?,?,?,?,?) RETURNING id,employee_id,task_id,effective_date,rate
                """, actor.farm(),employee,task,effective,rate);
        audit.record(actor,"RATE_CHANGED",(long)result.get("id"),"","",result);
        return result;
    }

    private Map<String,Object> employee(Actor actor, long id) {
        return db.one("SELECT " + EMPLOYEE_FIELDS + (actor.owner() ? ",default_rate" : "") +
                " FROM employees WHERE farm_id=? AND id=?", actor.farm(),id);
    }

    private Map<String,Object> task(Actor actor, long id) {
        return db.one("SELECT " + TASK_FIELDS + ",default_rate FROM tasks WHERE farm_id=? AND id=?",actor.farm(),id);
    }
}
