package com.agriledger.business;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.common.*;
import com.agriledger.farm.FarmClock;
import com.agriledger.security.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@Service
public class Finance {
    private final Database db;
    private final FarmClock clock;
    private final Audit audit;

    public Finance(Database db, FarmClock clock, Audit audit) {
        this.db=db;
        this.clock=clock;
        this.audit=audit;
    }

    public record Scope(@Positive Long plantationId, @Positive Long blockId) {
        static Scope of(Map<String,Object> row) { return new Scope((Long)row.get("plantation_id"),(Long)row.get("block_id")); }
    }
    public record Line(long account, BigDecimal amount) {}
    public record Posting(LocalDate date, String kind, String description, Scope scope,
                          Long contact, Long document, Long reverses, LocalDate due, String reference, String method) {}
    public record Request(@NotNull UUID requestKey, @NotNull LocalDate date, @NotNull Kind kind,
                          @NotNull @Positive @Digits(integer=14,fraction=2) BigDecimal amount,
                          @Positive Long accountId, @Positive Long otherAccountId, @Positive Long contactId, @Positive Long documentId,
                          @Valid Scope scope, @Size(max=500) String description, @Size(max=120) String reference,
                          Method paymentMethod, LocalDate dueDate, @PositiveOrZero @Digits(integer=14,fraction=2) BigDecimal interest) {}
    public enum Kind { INCOME, EXPENSE, CREDIT_INCOME, CREDIT_EXPENSE, COLLECT, SETTLE, TRANSFER, OPENING, CAPITAL, WITHDRAWAL,
                       LOAN_RECEIPT, LOAN_REPAYMENT, ASSET_PURCHASE }
    public enum Method { CASH, UPI, BANK_TRANSFER, CHEQUE, CARD, OTHER }
    enum AccountKind { CASH,BANK,INCOME,EXPENSE,LOAN,ASSET }

    public void lock(Actor actor) {
        db.one("SELECT id FROM farms WHERE id=? FOR UPDATE",actor.farm());
    }

    public void validate(Actor actor,LocalDate date,Scope scope) {
        if (date.isBefore(LocalDate.of(1900,1,1)) || date.isAfter(clock.now(actor.farm()).toLocalDate()))
            throw DomainError.invalid("Use a posting date from 1900 through today.");
        validateScope(actor,scope);
    }

    public void validateScope(Actor actor,Scope scope) {
        if (scope == null) return;
        if (scope.plantationId()!=null) db.one("SELECT id FROM plantations WHERE farm_id=? AND id=?",actor.farm(),scope.plantationId());
        if (scope.blockId()!=null)
            db.one("SELECT id FROM plantation_blocks WHERE farm_id=? AND plantation_id=? AND id=?",actor.farm(),scope.plantationId(),scope.blockId());
    }

    public long system(Actor actor,String code) {
        return db.sql.queryForObject("SELECT id FROM business_accounts WHERE farm_id=? AND code=?",Long.class,actor.farm(),code);
    }

    long account(Actor actor,Long id,String... kinds) {
        if (id==null) throw DomainError.invalid("Choose an account.");
        var account=db.one("SELECT kind FROM business_accounts WHERE farm_id=? AND id=?",actor.farm(),id);
        if (!Arrays.asList(kinds).contains(account.get("kind"))) throw DomainError.invalid("Choose an account of the appropriate type.");
        return id;
    }

    void party(Actor actor,Long contact,String kind) {
        if (contact==null) throw DomainError.invalid("Choose a buyer or supplier.");
        String found=(String)db.one("SELECT kind FROM business_contacts WHERE farm_id=? AND id=?",actor.farm(),contact).get("kind");
        if (!found.equals(kind) && !found.equals("BOTH")) throw DomainError.invalid("Choose a contact of the appropriate type.");
    }

    Map<String,Object> prior(Actor actor,UUID key,String hash) {
        var rows=db.rows("SELECT id,request_hash FROM business_journals WHERE farm_id=? AND request_key=?",actor.farm(),key);
        if (rows.isEmpty()) return null;
        var row=rows.getFirst();
        if (!hash.equals(row.get("request_hash"))) throw DomainError.conflict("The transaction key was already used with different details.");
        return journal(actor,(long)row.get("id"));
    }

    Map<String,Object> journal(Actor actor,long id) {
        return db.one("""
                SELECT j.id,j.kind,j.posted_on,j.description,j.plantation_id,j.block_id,j.contact_id,j.document_id,
                j.reverses_id,j.due_on,j.reference,j.payment_method,j.created_at
                FROM business_journals j WHERE j.farm_id=? AND j.id=?
                """,actor.farm(),id);
    }

    public long post(Actor actor,Posting data,List<Line> input,UUID key,String hash,String source) {
        return post(actor,data,input,key,hash,source,null);
    }

    public long post(Actor actor,Posting data,List<Line> input,UUID key,String hash,String source,Long employee) {
        var lines = input.stream().filter(line -> line.amount().signum()!=0).toList();
        if (lines.size()<2 || lines.stream().map(Line::amount).reduce(BigDecimal.ZERO,BigDecimal::add).signum()!=0)
            throw new IllegalArgumentException("A journal must balance.");
        Scope scope=data.scope()==null ? new Scope(null,null) : data.scope();
        long id=db.sql.queryForObject("""
                INSERT INTO business_journals(farm_id,posted_on,kind,description,plantation_id,block_id,contact_id,document_id,reverses_id,
                  due_on,reference,payment_method,request_key,request_hash,source_key,recorded_by,employee_id)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id
                """,Long.class,actor.farm(),data.date(),data.kind(),data.description(),scope.plantationId(),scope.blockId(),
                data.contact(),data.document(),data.reverses(),data.due(),clean(data.reference()),data.method(),key,hash,source,actor.id(),employee);
        db.sql.batchUpdate("INSERT INTO business_lines(farm_id,journal_id,account_id,amount) VALUES (?,?,?,?)",
                lines.stream().map(line -> new Object[]{actor.farm(),id,line.account(),line.amount()}).toList());
        audit.record(actor,"JOURNAL_POSTED",id,data.kind(),"",Map.of("date",data.date(),"debits",
                lines.stream().map(Line::amount).filter(amount -> amount.signum()>0).reduce(BigDecimal.ZERO,BigDecimal::add)));
        return id;
    }

    @Transactional
    public List<Map<String,Object>> expenses(Actor actor,List<Request> requests) {
        var keys=new HashSet<UUID>();
        if (requests.stream().anyMatch(request -> request.kind()!=Kind.EXPENSE || !keys.add(request.requestKey())))
            throw DomainError.invalid("Each expense needs a different transaction key.");
        return requests.stream().map(request -> transact(actor,request)).toList();
    }

    @Transactional
    public Map<String,Object> transact(Actor actor,Request request) {
        lock(actor);
        String hash=fingerprint(request);
        var prior=prior(actor,request.requestKey(),hash);
        if (prior!=null) return prior;
        validate(actor,request.date(),request.scope());
        var amount=request.amount().setScale(2);
        var kind=request.kind();
        Long contact=request.contactId();
        Long document=request.documentId();
        Scope scope=request.scope();
        if (request.dueDate()!=null && request.dueDate().isBefore(request.date())) throw DomainError.invalid("Due date cannot precede the posting date.");
        if (contact!=null) db.one("SELECT id FROM business_contacts WHERE farm_id=? AND id=?",actor.farm(),contact);
        if (document!=null && kind!=Kind.COLLECT && kind!=Kind.SETTLE)
            throw DomainError.invalid("A source invoice belongs only on a settlement.");
        long debit;
        long credit;
        var extra = new ArrayList<Line>();
        switch (kind) {
            case INCOME -> { debit=cash(actor,request.accountId()); credit=account(actor,request.otherAccountId(),"INCOME"); }
            case EXPENSE -> { debit=account(actor,request.otherAccountId(),"EXPENSE"); credit=cash(actor,request.accountId()); }
            case CREDIT_INCOME -> { party(actor,contact,"BUYER"); debit=system(actor,"BUYERS"); credit=account(actor,request.otherAccountId(),"INCOME"); }
            case CREDIT_EXPENSE -> { party(actor,contact,"SUPPLIER"); debit=account(actor,request.otherAccountId(),"EXPENSE"); credit=system(actor,"SUPPLIERS"); }
            case TRANSFER -> { debit=cash(actor,request.otherAccountId()); credit=cash(actor,request.accountId()); }
            case OPENING,CAPITAL -> { debit=cash(actor,request.accountId()); credit=system(actor,"CAPITAL"); }
            case WITHDRAWAL -> { debit=system(actor,"CAPITAL"); credit=cash(actor,request.accountId()); }
            case LOAN_RECEIPT -> { debit=cash(actor,request.accountId()); credit=account(actor,request.otherAccountId(),"LOAN"); }
            case LOAN_REPAYMENT -> {
                debit=account(actor,request.otherAccountId(),"LOAN"); credit=cash(actor,request.accountId());
                var principal=db.sql.queryForObject("""
                        SELECT -coalesce(sum(l.amount),0) FROM business_lines l JOIN business_journals j
                        ON j.id=l.journal_id AND j.farm_id=l.farm_id WHERE l.farm_id=? AND l.account_id=? AND j.posted_on<=?
                        """,BigDecimal.class,actor.farm(),debit,request.date());
                if (amount.compareTo(principal)>0) throw DomainError.conflict("Principal payment exceeds the loan balance.");
                if (request.interest()!=null && request.interest().signum()>0) {
                    extra.add(new Line(system(actor,"INTEREST"),request.interest()));
                    extra.add(new Line(credit,request.interest().negate()));
                }
            }
            case ASSET_PURCHASE -> { debit=account(actor,request.otherAccountId(),"ASSET"); credit=cash(actor,request.accountId()); }
            case COLLECT,SETTLE -> {
                if (document==null) throw DomainError.invalid("Choose an outstanding invoice.");
                var invoice=journal(actor,document);
                boolean collection=kind==Kind.COLLECT;
                String originalKind=String.valueOf(invoice.get("kind"));
                if (!(collection ? Set.of("CREDIT_INCOME","CREDIT_SALE") : Set.of("CREDIT_EXPENSE","CREDIT_PURCHASE")).contains(originalKind))
                    throw DomainError.invalid("Choose the appropriate invoice.");
                if (request.date().isBefore((LocalDate)invoice.get("posted_on"))) throw DomainError.invalid("Settlement cannot precede the invoice.");
                var due=outstanding(actor,document);
                if (amount.compareTo(due)>0) throw DomainError.conflict("Settlement exceeds the unpaid amount.");
                debit=collection ? cash(actor,request.accountId()) : system(actor,"SUPPLIERS");
                credit=collection ? system(actor,"BUYERS") : cash(actor,request.accountId());
                contact=(Long)invoice.get("contact_id");
                scope=Scope.of(invoice);
            }
            default -> throw DomainError.invalid("Unsupported posting.");
        }
        if (debit==credit) throw DomainError.invalid("Choose two different accounts.");
        extra.add(new Line(debit,amount));
        extra.add(new Line(credit,amount.negate()));
        String description=clean(request.description());
        long id=post(actor,new Posting(request.date(),kind.name(),description.isEmpty()?kind.name():description,scope,
                contact,document,null,request.dueDate(),request.reference(),request.paymentMethod()==null?null:request.paymentMethod().name()),
                extra,request.requestKey(),hash,null);
        return journal(actor,id);
    }

    public long cash(Actor actor,Long id) { return account(actor,id,"CASH","BANK"); }

    BigDecimal outstanding(Actor actor,long invoice) {
        return money(db.one(INVOICES + " AND j.id=?",actor.farm(),invoice).get("outstanding"));
    }

    static final String INVOICES="""
            SELECT j.id,j.kind,j.posted_on,j.due_on,j.reference,j.description,c.name AS contact,
                coalesce((SELECT sum(abs(l.amount)) FROM business_lines l JOIN business_accounts a
                    ON a.id=l.account_id AND a.farm_id=l.farm_id
                    WHERE l.farm_id=j.farm_id AND l.journal_id=j.id AND a.kind IN ('PAYABLE','RECEIVABLE')),0) AS amount,
                coalesce((SELECT sum(l.amount) * CASE WHEN j.kind IN ('CREDIT_INCOME','CREDIT_SALE') THEN 1 ELSE -1 END
                    FROM business_lines l JOIN business_accounts a ON a.id=l.account_id AND a.farm_id=l.farm_id
                    JOIN business_journals p ON p.id=l.journal_id AND p.farm_id=l.farm_id
                    WHERE l.farm_id=j.farm_id AND a.kind IN ('PAYABLE','RECEIVABLE')
                    AND (p.id=j.id OR p.document_id=j.id OR p.reverses_id=j.id)),0) AS outstanding
            FROM business_journals j LEFT JOIN business_contacts c ON c.id=j.contact_id AND c.farm_id=j.farm_id
            WHERE j.farm_id=? AND j.kind IN ('CREDIT_INCOME','CREDIT_EXPENSE','CREDIT_SALE','CREDIT_PURCHASE')
            """;

    @Transactional
    public Map<String,Object> reverse(Actor actor,long id,LocalDate date,String reason,UUID key) {
        lock(actor);
        String hash=fingerprint(List.of(id,date,reason));
        var replay=prior(actor,key,hash);
        if (replay!=null) return replay;
        var original=journal(actor,id);
        validate(actor,date,null);
        if (date.isBefore((LocalDate)original.get("posted_on"))) throw DomainError.invalid("Reversal cannot precede the original posting.");
        if (original.get("reverses_id")!=null || Boolean.TRUE.equals(db.sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM business_journals WHERE farm_id=? AND reverses_id=?)
                """,Boolean.class,actor.farm(),id))) throw DomainError.conflict("This journal cannot be reversed again.");
        if (Boolean.TRUE.equals(db.sql.queryForObject("SELECT EXISTS(SELECT 1 FROM stock_operations WHERE farm_id=? AND journal_id=?)",
                Boolean.class,actor.farm(),id))) throw DomainError.conflict("Reverse this record from Inventory.");
        if (Boolean.TRUE.equals(db.sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM plantation_assets WHERE farm_id=? AND journal_id=?
                    UNION ALL SELECT 1 FROM asset_services WHERE farm_id=? AND journal_id=?)
                """,Boolean.class,actor.farm(),id,actor.farm(),id))) throw DomainError.conflict("This journal is linked to an equipment record.");
        if (Boolean.TRUE.equals(db.sql.queryForObject("SELECT EXISTS(SELECT 1 FROM ledger_entries l JOIN business_journals j ON j.farm_id=l.farm_id AND j.source_key='worker-ledger:'||l.id::text WHERE j.farm_id=? AND j.id=?)",Boolean.class,actor.farm(),id)))
            throw DomainError.conflict("Correct the source labour entry.");
        checkSettlements(actor,id);
        return journal(actor,reversePosting(actor,original,date,reason,key,hash));
    }

    void checkSettlements(Actor actor,long id) {
        if (Boolean.TRUE.equals(db.sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM business_journals j WHERE j.farm_id=? AND j.document_id=?
                  AND j.kind IN ('COLLECT','SETTLE') AND NOT EXISTS
                    (SELECT 1 FROM business_journals r WHERE r.farm_id=j.farm_id AND r.reverses_id=j.id))
                """,Boolean.class,actor.farm(),id))) throw DomainError.conflict("Reverse active settlements before reversing this invoice.");
    }

    long reversePosting(Actor actor,Map<String,Object> original,LocalDate date,String reason,UUID key,String hash) {
        long id=(long)original.get("id");
        var lines=db.sql.query("SELECT account_id,-amount AS amount FROM business_lines WHERE farm_id=? AND journal_id=?",
                (rs,n)->new Line(rs.getLong(1),rs.getBigDecimal(2)),actor.farm(),id);
        return post(actor,new Posting(date,"REVERSAL",reason,Scope.of(original),(Long)original.get("contact_id"),
                (Long)original.get("document_id"),id,null,(String)original.get("reference"),(String)original.get("payment_method")),
                lines,key,hash,null);
    }
}

@RestController
@RequestMapping("/api/v1/business")
class FinanceApi {
    private final Finance finance;
    private final Database db;
    private final Audit audit;

    FinanceApi(Finance finance,Database db,Audit audit) { this.finance=finance; this.db=db; this.audit=audit; }

    record Account(@NotBlank @Size(max=120) String name,@NotNull Finance.AccountKind kind,
                   @Pattern(regexp="[0-9]{0,4}") String lastDigits) {}
    record Reversal(@NotNull UUID requestKey,@NotNull LocalDate date,@NotBlank @Size(max=500) String reason) {}
    record Budget(@NotBlank @Size(max=120) String name,@NotNull LocalDate from,@NotNull LocalDate to,
                  @NotNull @Positive @Digits(integer=14,fraction=2) BigDecimal amount,
                  @Positive Long plantationId,@Positive Long accountId,@Min(1) @Max(100) int threshold) {}

    @GetMapping("/accounts")
    public List<Map<String,Object>> accounts(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("""
                SELECT a.id,a.name,a.kind,a.masked_number,a.code,
                       coalesce(sum(l.amount),0) *
                       CASE WHEN a.kind IN ('INCOME','PAYABLE','EQUITY','LOAN','WAGES_PAYABLE') THEN -1 ELSE 1 END AS balance
                FROM business_accounts a LEFT JOIN business_lines l ON a.farm_id=l.farm_id AND a.id=l.account_id
                WHERE a.farm_id=? GROUP BY a.id ORDER BY a.kind,a.name,a.id
                """,actor.farm());
    }

    @PostMapping("/accounts")
    @Transactional
    public Map<String,Object> account(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Account input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        String digits=clean(input.lastDigits());
        if (!digits.isEmpty() && (input.kind()!=Finance.AccountKind.BANK || digits.length()!=4))
            throw DomainError.invalid("Use the last four digits for a bank account.");
        var result=db.one("""
                INSERT INTO business_accounts(farm_id,code,name,kind,masked_number)
                VALUES (?,?,?,?,?) RETURNING id,name,kind,masked_number
                """,actor.farm(),UUID.randomUUID().toString(),clean(input.name()),input.kind().name(),digits.isEmpty()?"":"****"+digits);
        audit.record(actor,"ACCOUNT_CREATED",(long)result.get("id"),"","",result);
        return result;
    }

    @GetMapping("/transactions")
    public List<Map<String,Object>> list(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="0") int page,
                                        @RequestParam(defaultValue="50") int size) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("""
                SELECT j.id,j.posted_on,j.kind,j.description,j.reference,j.reverses_id,c.name AS contact,
                  sum(l.amount) FILTER(WHERE l.amount>0) AS debit,sum(-l.amount) FILTER(WHERE l.amount<0) AS credit,
                  EXISTS(SELECT 1 FROM business_journals r WHERE r.farm_id=j.farm_id AND r.reverses_id=j.id) AS reversed,
                  EXISTS(SELECT 1 FROM stock_operations s WHERE s.farm_id=j.farm_id AND s.journal_id=j.id) AS inventory_linked,
                  (j.source_key IS NOT NULL OR EXISTS(SELECT 1 FROM plantation_assets a WHERE a.farm_id=j.farm_id AND a.journal_id=j.id)
                  OR EXISTS(SELECT 1 FROM asset_services a WHERE a.farm_id=j.farm_id AND a.journal_id=j.id)) AS source_linked
                FROM business_journals j JOIN business_lines l ON l.farm_id=j.farm_id AND l.journal_id=j.id
                LEFT JOIN business_contacts c ON c.farm_id=j.farm_id AND c.id=j.contact_id
                WHERE j.farm_id=? GROUP BY j.id,c.name ORDER BY j.posted_on DESC,j.id DESC LIMIT ? OFFSET ?
                """,actor.farm(),size,offset(page,size));
    }

    @PostMapping("/transactions")
    public Map<String,Object> create(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Finance.Request input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return finance.transact(actor,input);
    }

    @PostMapping("/transactions/{id}/reverse")
    public Map<String,Object> reverse(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@Valid @RequestBody Reversal input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return finance.reverse(actor,id,input.date(),clean(input.reason()),input.requestKey());
    }

    @GetMapping("/invoices")
    public List<Map<String,Object>> invoices(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows(Finance.INVOICES+" ORDER BY j.posted_on DESC,j.id DESC",actor.farm());
    }

    @GetMapping("/budgets")
    public List<Map<String,Object>> budgets(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("""
                SELECT b.id,b.name,b.from_date,b.to_date,b.amount,b.threshold,coalesce((
                    SELECT sum(l.amount) FROM business_lines l JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id
                    JOIN business_journals j ON j.id=l.journal_id AND j.farm_id=l.farm_id
                    WHERE l.farm_id=b.farm_id AND a.kind IN ('EXPENSE','COGS') AND j.posted_on BETWEEN b.from_date AND b.to_date
                    AND (b.plantation_id IS NULL OR j.plantation_id=b.plantation_id) AND (b.account_id IS NULL OR l.account_id=b.account_id)
                ),0) AS actual FROM business_budgets b WHERE b.farm_id=? ORDER BY b.to_date,b.id
                """,actor.farm());
    }

    @PostMapping("/budgets")
    @Transactional
    public Map<String,Object> budget(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Budget input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        if (input.to().isBefore(input.from())) throw DomainError.invalid("Budget end cannot precede the start.");
        if (input.accountId()!=null) finance.account(actor,input.accountId(),"EXPENSE","COGS");
        var saved=db.one("""
                INSERT INTO business_budgets(farm_id,name,from_date,to_date,amount,plantation_id,account_id,threshold)
                VALUES (?,?,?,?,?,?,?,?) RETURNING id,name
                """,actor.farm(),clean(input.name()),input.from(),input.to(),input.amount(),input.plantationId(),input.accountId(),input.threshold());
        audit.record(actor,"BUDGET_CREATED",(long)saved.get("id"),"","",saved);
        return saved;
    }
}
