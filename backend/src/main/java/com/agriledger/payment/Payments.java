package com.agriledger.payment;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.business.Finance;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.agriledger.common.*;
import com.agriledger.employee.EmployeeRepository;
import com.agriledger.farm.FarmClock;
import com.agriledger.ledger.Ledger;
import com.agriledger.security.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments")
public class Payments {
    private static final String READ = """
            SELECT p.id,p.employee_id,e.name AS employee,p.amount,p.advance_amount,p.payment_type,p.method,p.payment_date,
                   p.reference,p.notes,p.created_at,p.recorded_by,p.corrects_payment_id,p.business_account_id,
                   EXISTS(SELECT 1 FROM ledger_entries l WHERE l.payment_id=p.id AND l.kind='REVERSAL') AS reversed,
                   (SELECT replacement.id FROM payments replacement WHERE replacement.farm_id=p.farm_id
                     AND replacement.corrects_payment_id=p.id) AS corrected_by
            FROM payments p JOIN employees e ON p.farm_id=e.farm_id AND p.employee_id=e.id
            """;
    private final Database db;
    private final EmployeeRepository employees;
    private final FarmClock clock;
    private final Ledger ledger;
    private final Audit audit;
    private final Finance finance;

    public Payments(Database db, EmployeeRepository employees, FarmClock clock, Ledger ledger, Audit audit, Finance finance) {
        this.db = db;
        this.employees = employees;
        this.clock = clock;
        this.ledger = ledger;
        this.audit = audit;
        this.finance = finance;
    }

    public enum Method { CASH, UPI, BANK_TRANSFER }
    public record Payment(@Positive long employeeId,@NotNull @Positive @Digits(integer=12,fraction=2) BigDecimal amount,
                          @NotNull LocalDate date,@NotNull Method method,@Size(max=120) String reference,
                          @Size(max=500) String notes,boolean confirmAdvance,
                          @PositiveOrZero @Digits(integer=12,fraction=2) BigDecimal approvedAdvanceAmount,
                          @JsonInclude(JsonInclude.Include.NON_NULL) @Positive Long businessAccountId) {}
    public record Reversal(@NotBlank @Size(max=500) String reason) {}
    public record Correction(@NotNull @Valid Payment payment, @NotBlank @Size(max=500) String reason) {}

    @GetMapping
    public List<Map<String,Object>> list(@AuthenticationPrincipal Jwt jwt,
                                         @RequestParam(required=false) Long employeeId,
                                         @RequestParam(required=false) Method method,
                                         @RequestParam(defaultValue="1900-01-01") LocalDate from,
                                         @RequestParam(defaultValue="9999-12-31") LocalDate to,
                                         @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="50") int size) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        String methodName = method == null ? null : method.name();
        return db.rows(READ + """
                WHERE p.farm_id=? AND p.payment_date BETWEEN ? AND ?
                AND (cast(? AS bigint) IS NULL OR p.employee_id=?) AND (cast(? AS text) IS NULL OR p.method=?)
                ORDER BY p.payment_date DESC,p.id DESC LIMIT ? OFFSET ?
                """,actor.farm(),from,to,employeeId,employeeId,methodName,methodName,size,offset(page,size));
    }

    @GetMapping("/{id}")
    public Map<String,Object> receipt(@AuthenticationPrincipal Jwt jwt,@PathVariable long id) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        return receipt(actor,id);
    }

    @PostMapping
    @Transactional
    public Map<String,Object> pay(@AuthenticationPrincipal Jwt jwt,@RequestHeader("Idempotency-Key") UUID key,
                                  @Valid @RequestBody Payment input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        employees.lock(input.employeeId(),actor.farm());
        return record(actor,key,input,null,"");
    }

    @GetMapping("/{id}/correction-preview")
    public Map<String,BigDecimal> correctionPreview(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,
                                                     @RequestParam LocalDate date) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        var original = receipt(actor,id);
        if (Boolean.TRUE.equals(original.get("reversed"))) throw DomainError.conflict("Payment already reversed or corrected.");
        long employee = (long)original.get("employee_id");
        return Map.of("available",ledger.availableOn(actor,employee,date,id),
                "balance",money(ledger.totals(actor,employee).get("balance")).add(money(original.get("amount"))));
    }

    @PostMapping("/{id}/corrections")
    @Transactional
    public Map<String,Object> correct(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,
                                      @RequestHeader("Idempotency-Key") UUID key,@Valid @RequestBody Correction input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        long employee = (long)receipt(actor,id).get("employee_id");
        if (input.payment().employeeId() != employee) throw DomainError.invalid("The replacement must be for the original employee.");
        employees.lock(employee,actor.farm());
        return record(actor,key,input.payment(),receipt(actor,id),clean(input.reason()));
    }

    private Map<String,Object> record(Actor actor,UUID key,Payment input,Map<String,Object> original,String reason) {
        Long originalId = original == null ? null : (Long)original.get("id");
        var normalized = new Payment(input.employeeId(),input.amount().setScale(2),input.date(),input.method(),
                clean(input.reference()),clean(input.notes()),false,null,input.businessAccountId());
        String hash = fingerprint(originalId == null ? normalized : List.of(originalId,normalized,reason));
        var prior = db.rows("SELECT id,request_hash FROM payments WHERE farm_id=? AND request_key=?",actor.farm(),key);
        if (!prior.isEmpty()) return replay(actor,hash,prior.getFirst());
        if (original != null && Boolean.TRUE.equals(original.get("reversed")))
            throw DomainError.conflict("Payment already reversed or corrected.");
        if (input.date().isAfter(clock.now(actor.farm()).toLocalDate())) throw DomainError.invalid("Payment date is in the future.");
        if (input.businessAccountId()!=null) finance.cash(actor,input.businessAccountId());
        var available = ledger.availableOn(actor,input.employeeId(),input.date(),originalId == null ? 0 : originalId);
        var advance = input.amount().subtract(available).max(BigDecimal.ZERO);
        if (advance.signum() > 0 && (!input.confirmAdvance() || input.approvedAdvanceAmount() == null
                || advance.compareTo(input.approvedAdvanceAmount()) > 0))
            throw DomainError.conflict("Confirm the advance amount using the latest available balance.");
        var type = advance.signum() > 0 ? "ADVANCE" : input.amount().compareTo(available) == 0 ? "FULL" : "PARTIAL";
        var rows = db.rows("""
                INSERT INTO payments(farm_id,employee_id,amount,advance_amount,payment_type,method,payment_date,reference,notes,
                    recorded_by,request_key,request_hash,corrects_payment_id,business_account_id) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT (farm_id,request_key) DO NOTHING RETURNING id
                """,actor.farm(),input.employeeId(),input.amount(),advance,type,input.method().name(),input.date(),
                clean(input.reference()),clean(input.notes()),actor.id(),key,hash,originalId,input.businessAccountId());
        if (rows.isEmpty()) return replay(actor,hash,db.one(
                "SELECT id,request_hash FROM payments WHERE farm_id=? AND request_key=?",actor.farm(),key));
        long id = (long)rows.getFirst().get("id");
        if (original != null) {
            ledger.append(actor,input.employeeId(),(LocalDate)original.get("payment_date"),"REVERSAL",
                    money(original.get("amount")),null,originalId,reason);
        }
        ledger.append(actor,input.employeeId(),input.date(),"PAYMENT",input.amount().negate(),null,id,"");
        var result = receipt(actor,id);
        if (original == null) audit.record(actor,"PAYMENT_RECORDED",id,advance.signum() > 0 ? "Advance confirmed" : "","",result);
        else audit.record(actor,"PAYMENT_CORRECTED",id,reason,original,result);
        return result;
    }

    @PostMapping("/{id}/reverse")
    @Transactional
    public Map<String,Object> reverse(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@Valid @RequestBody Reversal input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        long employee = (long)receipt(actor,id).get("employee_id");
        employees.lock(employee,actor.farm());
        var before = receipt(actor,id);
        if (Boolean.TRUE.equals(before.get("reversed"))) throw DomainError.conflict("Payment already reversed.");
        ledger.append(actor,employee,clock.now(actor.farm()).toLocalDate(),"REVERSAL",money(before.get("amount")),null,id,
                clean(input.reason()));
        var result = receipt(actor,id);
        audit.record(actor,"PAYMENT_REVERSED",id,clean(input.reason()),before,result);
        return result;
    }

    private Map<String,Object> replay(Actor actor,String hash,Map<String,Object> prior) {
        if (!hash.equals(prior.get("request_hash"))) throw DomainError.conflict("This payment key was already used for a different request.");
        return receipt(actor,(long)prior.get("id"));
    }

    private Map<String,Object> receipt(Actor actor,long id) {
        return db.one(READ + " WHERE p.farm_id=? AND p.id=?",actor.farm(),id);
    }
}
