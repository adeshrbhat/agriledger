package com.agriledger.business;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.common.*;
import com.agriledger.farm.FarmClock;
import com.agriledger.security.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/business")
public class WorkPlanning {
    static final String ELIGIBLE="""
            l.farm_id=? AND l.entry_date BETWEEN ? AND ? AND l.kind IN ('WAGE','CORRECTION')
            AND NOT EXISTS(SELECT 1 FROM payroll_items i WHERE i.entry_id=l.id)
            """;
    private final Finance finance;
    private final Database db;
    private final FarmClock clock;
    private final Audit audit;
    public WorkPlanning(Finance finance,Database db,FarmClock clock,Audit audit){this.finance=finance;this.db=db;this.clock=clock;this.audit=audit;}
    enum Status { SCHEDULED,IN_PROGRESS,COMPLETED,CANCELLED }
    record Assignment(@Positive long employeeId,@Positive long taskId,@NotNull LocalDate date,@Valid Finance.Scope scope,
                      @Size(max=500) String notes) {}
    record State(@NotNull Status status) {}
    record Run(@NotNull LocalDate from,@NotNull LocalDate to,@NotNull UUID requestKey) {}

    @GetMapping("/assignments")
    public List<Map<String,Object>> assignments(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="0") int page) {
        var actor=Actor.from(jwt);
        return db.rows("""
                SELECT a.id,e.name AS employee,t.name AS task,p.name AS plantation,b.name AS block,a.work_date,a.status,a.notes
                FROM work_assignments a JOIN employees e ON e.farm_id=a.farm_id AND e.id=a.employee_id
                JOIN tasks t ON t.farm_id=a.farm_id AND t.id=a.task_id
                LEFT JOIN plantations p ON p.farm_id=a.farm_id AND p.id=a.plantation_id
                LEFT JOIN plantation_blocks b ON b.farm_id=a.farm_id AND b.id=a.block_id AND b.plantation_id=a.plantation_id
                WHERE a.farm_id=? ORDER BY a.work_date DESC,a.id DESC LIMIT 50 OFFSET ?
                """,actor.farm(),offset(page,50));
    }

    @PostMapping("/assignments")
    @Transactional
    public Map<String,Object> assign(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Assignment input) {
        var actor=Actor.from(jwt);
        db.one("SELECT id FROM employees WHERE farm_id=? AND id=? AND active",actor.farm(),input.employeeId());
        db.one("SELECT id FROM tasks WHERE farm_id=? AND id=? AND active",actor.farm(),input.taskId());
        if(input.date().isBefore(clock.now(actor.farm()).toLocalDate())) throw DomainError.invalid("Choose today or a future work date.");
        var scope=input.scope();
        finance.validateScope(actor,scope);
        var row=db.one("""
                INSERT INTO work_assignments(farm_id,employee_id,task_id,work_date,plantation_id,block_id,notes,assigned_by)
                VALUES (?,?,?,?,?,?,?,?) RETURNING id,status,work_date
                """,actor.farm(),input.employeeId(),input.taskId(),input.date(),scope==null?null:scope.plantationId(),
                scope==null?null:scope.blockId(),clean(input.notes()),actor.id());
        audit.record(actor,"WORK_ASSIGNED",(long)row.get("id"),"","",row);
        return row;
    }

    @PatchMapping("/assignments/{id}/status")
    @Transactional
    public Map<String,Object> state(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@Valid @RequestBody State input) {
        var actor=Actor.from(jwt);
        var before=db.one("SELECT status FROM work_assignments WHERE farm_id=? AND id=? FOR UPDATE",actor.farm(),id);
        Status from=Status.valueOf((String)before.get("status"));
        if (from==input.status()) return before;
        if (from==Status.COMPLETED||from==Status.CANCELLED||input.status()==Status.SCHEDULED)
            throw DomainError.conflict("This assignment cannot be reopened.");
        var result=db.one("UPDATE work_assignments SET status=? WHERE farm_id=? AND id=? RETURNING id,status",
                input.status().name(),actor.farm(),id);
        audit.record(actor,"ASSIGNMENT_STATUS",id,"",before,result);
        return result;
    }

    @GetMapping("/payroll/preview")
    public List<Map<String,Object>> preview(@AuthenticationPrincipal Jwt jwt,@RequestParam LocalDate from,@RequestParam LocalDate to) {
        var actor=Actor.from(jwt);actor.requireOwner();
        range(actor,from,to);
        return db.rows("""
                SELECT e.id,e.name AS employee,count(*) AS entries,sum(l.amount) AS wages
                FROM ledger_entries l JOIN employees e ON e.farm_id=l.farm_id AND e.id=l.employee_id
                WHERE
                """+ELIGIBLE+" GROUP BY e.id ORDER BY e.name,e.id",actor.farm(),from,to);
    }

    @PostMapping("/payroll/approve")
    @Transactional
    public Map<String,Object> approve(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Run input) {
        var actor=Actor.from(jwt);actor.requireOwner();range(actor,input.from(),input.to());
        finance.lock(actor);
        var existing=db.rows("SELECT id,from_date,to_date FROM payroll_runs WHERE farm_id=? AND request_key=?",actor.farm(),input.requestKey());
        if(!existing.isEmpty()){
            var row=existing.getFirst();
            if(!input.from().equals(row.get("from_date"))||!input.to().equals(row.get("to_date"))) throw DomainError.conflict("Payroll request key was reused.");
            return row;
        }
        var row=db.one("""
                INSERT INTO payroll_runs(farm_id,from_date,to_date,request_key,approved_by)
                VALUES (?,?,?,?,?) RETURNING id,from_date,to_date
                """,actor.farm(),input.from(),input.to(),input.requestKey(),actor.id());
        long id=(long)row.get("id");
        int count=db.sql.update("""
                INSERT INTO payroll_items(farm_id,run_id,employee_id,entry_id)
                SELECT l.farm_id,?,l.employee_id,l.id FROM ledger_entries l WHERE
                """+ELIGIBLE,id,actor.farm(),input.from(),input.to());
        if(count==0) throw DomainError.conflict("There are no unapproved earnings in this period.");
        audit.record(actor,"PAYROLL_APPROVED",id,"",null,Map.of("entries",count,"from",input.from(),"to",input.to()));
        return row;
    }

    @GetMapping("/payroll")
    public List<Map<String,Object>> runs(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="0") int page) {
        var actor=Actor.from(jwt);actor.requireOwner();
        return db.rows("""
                SELECT r.id,r.from_date,r.to_date,count(DISTINCT i.employee_id) AS workers,sum(l.amount) AS wages
                FROM payroll_runs r JOIN payroll_items i ON i.farm_id=r.farm_id AND i.run_id=r.id
                JOIN ledger_entries l ON l.farm_id=i.farm_id AND l.id=i.entry_id WHERE r.farm_id=?
                GROUP BY r.id ORDER BY r.id DESC LIMIT 50 OFFSET ?
                """,actor.farm(),offset(page,50));
    }

    private void range(Actor actor,LocalDate from,LocalDate to){
        if (from.isAfter(to)||to.isAfter(clock.now(actor.farm()).toLocalDate())||from.isBefore(LocalDate.of(1900,1,1)))
            throw DomainError.invalid("Choose a valid payroll period through today.");
    }
}
