package com.agriledger.business;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.common.*;
import com.agriledger.farm.FarmClock;
import com.agriledger.security.Actor;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.*;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.*;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/v1/business/statements")
public class Statements {
    static final int MAX_ROWS=10_000;
    private static final JsonMapper JSON=new JsonMapper();
    private static final String FINANCE_SCOPE="""
            j.farm_id=:farm AND (CAST(:plantation AS bigint) IS NULL OR j.plantation_id=:plantation)
            AND (CAST(:block AS bigint) IS NULL OR j.block_id=:block)
            AND (CAST(:contact AS bigint) IS NULL OR j.contact_id=:contact)
            """;
    private static final String STOCK_SCOPE="""
            s.farm_id=:farm AND (CAST(:plantation AS bigint) IS NULL OR s.plantation_id=:plantation)
            AND (CAST(:block AS bigint) IS NULL OR s.block_id=:block)
            AND (CAST(:item AS bigint) IS NULL OR m.item_id=:item)
            AND (CAST(:warehouse AS bigint) IS NULL OR m.warehouse_id=:warehouse)
            """;
    private final Database db;
    private final FarmClock clock;
    private final Audit audit;
    private final RestClient exporter;

    public Statements(Database db,FarmClock clock,Audit audit,@Value("${app.analytics-url}") String url,
                      @Value("${app.analytics-key}") String key) {
        this.db=db; this.clock=clock; this.audit=audit;
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(90));
        exporter=RestClient.builder().baseUrl(url).requestFactory(factory).defaultHeader("X-Analytics-Key",key).build();
    }

    public enum Module { FINANCE,INCOME,EXPENSES,CASH_BANK,CASH_FLOW,PROFIT_LOSS,TRIAL_BALANCE,BALANCE_SHEET,LABOUR,ATTENDANCE,WAGES,WAGE_PAYMENTS,
                        PAYROLL,ADVANCES,INVENTORY,PURCHASES,CONSUMPTION,HARVEST,PROCESSING,SALES,BUYERS,SUPPLIERS,LOANS,CAPITAL,
                        EQUIPMENT,FIELD_RECORDS,BUDGETS }
    enum Format {
        PDF("application/pdf"),XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        CSV("text/csv;charset=UTF-8"),HTML("text/html;charset=UTF-8"),ZIP("application/zip");
        final String mime;
        Format(String mime){this.mime=mime;}
    }
    public record Filters(@NotNull LocalDate from,@NotNull LocalDate to,@NotEmpty @Size(max=27) Set<@NotNull Module> modules,
                          @Positive Long plantationId,@Positive Long blockId,@Positive Long accountId,@Positive Long employeeId,
                          @Positive Long itemId,@Positive Long warehouseId,@Positive Long contactId,
                          @Pattern(regexp="en|kn") String language) {}
    public record Section(String title,List<String> columns,List<List<Object>> rows,int count) {
        Section preview() { return new Section(title,columns,rows.subList(0,Math.min(50,rows.size())),count); }
    }
    public record Book(UUID reference,String organization,String owner,String currency,LocalDate from,LocalDate to,
                       String timezone,Instant generatedAt,String accountingBasis,String language,
                       Map<String,String> filters,List<Section> sections) {
        Book preview(){return new Book(reference,organization,owner,currency,from,to,timezone,generatedAt,accountingBasis,language,filters,
                sections.stream().map(Section::preview).toList());}
    }

    @PostMapping("/preview")
    @Transactional(isolation=Isolation.REPEATABLE_READ)
    public Book preview(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Filters input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var today=clock.now(actor.farm()).toLocalDate();
        if (input.to().isBefore(input.from()) || input.from().isBefore(LocalDate.of(1900,1,1)) || input.to().isAfter(today))
            throw DomainError.invalid("Choose a valid date range from 1900 through today.");
        if (input.blockId()!=null && input.plantationId()==null) throw DomainError.invalid("Select a plantation for the block filter.");
        var labels=new LinkedHashMap<String,String>();
        label(labels,"Plantation",input.plantationId(),actor,"SELECT name AS label FROM plantations WHERE id=? AND farm_id=?");
        if (input.blockId()!=null) {
            labels.put("Block",(String)db.one("SELECT name AS label FROM plantation_blocks WHERE id=? AND farm_id=? AND plantation_id=?",
                    input.blockId(),actor.farm(),input.plantationId()).get("label"));
        }
        label(labels,"Account",input.accountId(),actor,"SELECT concat_ws(' ',name,nullif(masked_number,'')) AS label FROM business_accounts WHERE id=? AND farm_id=?");
        label(labels,"Worker",input.employeeId(),actor,"SELECT name AS label FROM employees WHERE id=? AND farm_id=?");
        label(labels,"Item",input.itemId(),actor,"SELECT name AS label FROM stock_items WHERE id=? AND farm_id=?");
        label(labels,"Warehouse",input.warehouseId(),actor,"SELECT name AS label FROM stock_warehouses WHERE id=? AND farm_id=?");
        label(labels,"Buyer or supplier",input.contactId(),actor,"SELECT name AS label FROM business_contacts WHERE id=? AND farm_id=?");
        var args=new HashMap<String,Object>();
        args.put("farm",actor.farm()); args.put("from",input.from()); args.put("to",input.to());
        args.put("plantation",input.plantationId());args.put("block",input.blockId());args.put("contact",input.contactId());
        args.put("account",input.accountId());args.put("employee",input.employeeId());args.put("item",input.itemId());args.put("warehouse",input.warehouseId());
        var sections=new ArrayList<Section>();
        for(var module:input.modules().stream().sorted().toList()) {
            switch(module){
                case FINANCE -> { sections.add(profit(args)); sections.add(cashSummary(args)); sections.add(transactions(args,"Financial journal",null)); }
                case INCOME -> sections.add(transactions(args,"Income","INCOME"));
                case EXPENSES -> sections.add(transactions(args,"Expenses","EXPENSE"));
                case CASH_BANK -> { sections.add(cashSummary(args)); sections.add(cashRows(args)); }
                case CASH_FLOW -> sections.add(cashFlow(args));
                case PROFIT_LOSS -> { sections.add(profit(args)); sections.add(transactions(args,"Profit and loss detail","PROFIT_LOSS")); }
                case TRIAL_BALANCE -> sections.add(trial(args));
                case BALANCE_SHEET -> sections.add(balanceSheet(args));
                case LABOUR -> { sections.add(labourSummary(args)); sections.add(labourLedger(args,"Worker ledger",null)); sections.add(attendance(args)); }
                case ATTENDANCE -> sections.add(attendance(args));
                case WAGES -> sections.add(labourLedger(args,"Worker wages","WAGE"));
                case WAGE_PAYMENTS -> sections.add(labourLedger(args,"Worker payments","PAYMENT"));
                case PAYROLL -> sections.add(payroll(args));
                case ADVANCES -> sections.add(advances(args));
                case INVENTORY -> { sections.add(stockSummary(args)); sections.add(stockRows(args,"Stock movements",null)); }
                case PURCHASES -> sections.add(stockRows(args,"Stock purchases","PURCHASE"));
                case CONSUMPTION -> sections.add(stockRows(args,"Stock consumption","CONSUME"));
                case HARVEST -> sections.add(stockRows(args,"Harvest","HARVEST"));
                case PROCESSING -> sections.add(stockRows(args,"Processing","PROCESS"));
                case SALES -> sections.add(stockRows(args,"Sales","SALE"));
                case BUYERS -> sections.add(party(args,"BUYER"));
                case SUPPLIERS -> sections.add(party(args,"SUPPLIER"));
                case LOANS -> sections.add(transactions(args,"Loan activity","LOAN"));
                case CAPITAL -> sections.add(transactions(args,"Owner equity","EQUITY"));
                case EQUIPMENT -> sections.add(equipment(args));
                case FIELD_RECORDS -> sections.add(observations(args));
                case BUDGETS -> sections.add(budgets(args));
            }
            if (sections.stream().mapToInt(Section::count).sum()>MAX_ROWS)
                throw DomainError.invalid("Choose fewer sections or narrow the period to 10,000 detail rows.");
        }
        var farm=db.one("SELECT name,currency,timezone FROM farms WHERE id=?",actor.farm());
        var owner=db.sql.queryForObject("SELECT username FROM users WHERE farm_id=? AND id=?",String.class,actor.farm(),actor.id());
        var book=new Book(UUID.randomUUID(),(String)farm.get("name"),owner,((String)farm.get("currency")).strip(),
                input.from(),input.to(),(String)farm.get("timezone"),Instant.now(),"Accrual journals; cash movements shown separately",
                input.language()==null?"en":input.language(),labels,sections);
        String payload=JSON.writeValueAsString(book);
        if (payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>14_000_000)
            throw DomainError.invalid("This statement is too large. Narrow the selection.");
        db.sql.update("DELETE FROM statement_snapshots WHERE expires_at<=now() AND farm_id=? AND user_id=?",actor.farm(),actor.id());
        db.sql.update("""
                INSERT INTO statement_snapshots(id,farm_id,user_id,payload,expires_at) VALUES (?,?,?,?,now()+interval '45 minutes')
                """,book.reference(),actor.farm(),actor.id(),payload);
        audit.record(actor,"STATEMENT_PREVIEWED",actor.id(),book.reference().toString(),"",input);
        return book.preview();
    }

    @GetMapping("/{reference}/{format}")
    public ResponseEntity<byte[]> download(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID reference,@PathVariable Format format) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var row=db.one("""
                SELECT payload FROM statement_snapshots WHERE id=? AND farm_id=? AND user_id=? AND expires_at>now()
                """,reference,actor.farm(),actor.id());
        String extension=format.name().toLowerCase(Locale.ROOT);
        try {
            byte[] result=exporter.post().uri("/exports/"+extension).contentType(MediaType.APPLICATION_JSON)
                    .body((String)row.get("payload")).retrieve().body(byte[].class);
            if (result==null || result.length==0) throw new IllegalStateException("Missing export.");
            audit.record(actor,"STATEMENT_DOWNLOADED",actor.id(),reference.toString(),"",extension);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(format.mime))
                    .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=AgriLedger_Statement_"+reference.toString().substring(0,8)+"."+extension)
                    .body(result);
        } catch (RestClientException failure) {
            throw new DomainError(HttpStatus.SERVICE_UNAVAILABLE,"The export service is unavailable. Try again shortly.");
        }
    }

    private void label(Map<String,String> labels,String name,Long id,Actor actor,String sql) {
        if(id!=null) labels.put(name,(String)db.one(sql,id,actor.farm()).get("label"));
    }

    private Section section(String title,String columns,String sql,Map<String,Object> args) {
        var headers=List.of(columns.split("\\|"));
        var rows=db.namedRows(sql+" LIMIT "+(MAX_ROWS+1),args);
        return new Section(title,headers,rows.stream().map(row->row.values().stream().toList()).toList(),rows.size());
    }

    private Section profit(Map<String,Object> args) {
        return section("Profit and loss summary","Operating income|Cost of goods sold|Gross profit|Operating expenses|Net profit|Margin percent","""
                WITH totals AS (SELECT -coalesce(sum(l.amount) FILTER(WHERE a.kind='INCOME'),0) AS income,
                    coalesce(sum(l.amount) FILTER(WHERE a.kind='COGS'),0) AS cogs,
                    coalesce(sum(l.amount) FILTER(WHERE a.kind='EXPENSE'),0) AS expenses
                    FROM business_journals j JOIN business_lines l ON l.farm_id=j.farm_id AND l.journal_id=j.id
                    JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id WHERE
                """+FINANCE_SCOPE+"""
                    AND j.posted_on BETWEEN :from AND :to)
                SELECT income,cogs,income-cogs AS gross,expenses,income-cogs-expenses AS net,
                  CASE WHEN income<>0 THEN round((income-cogs-expenses)*100/income,2) END AS margin FROM totals
                """,args);
    }

    private Section cashSummary(Map<String,Object> args) {
        return section("Cash and bank summary","Account|Opening balance|Money in|Money out|Net movement|Closing balance|Transactions","""
                SELECT concat_ws(' ',a.name,nullif(a.masked_number,'')) AS account,
                  coalesce(sum(l.amount) FILTER(WHERE j.posted_on<:from),0) AS opening,
                  coalesce(sum(l.amount) FILTER(WHERE j.posted_on>=:from AND l.amount>0),0) AS received,
                  -coalesce(sum(l.amount) FILTER(WHERE j.posted_on>=:from AND l.amount<0),0) AS paid,
                  coalesce(sum(l.amount) FILTER(WHERE j.posted_on>=:from),0) AS net,
                  coalesce(sum(l.amount),0) AS closing,count(DISTINCT j.id) FILTER(WHERE j.posted_on>=:from) AS transactions
                FROM business_accounts a LEFT JOIN (business_lines l JOIN business_journals j ON j.id=l.journal_id AND j.farm_id=l.farm_id
                  AND j.posted_on<=:to AND
                """+FINANCE_SCOPE+"""
                ) ON a.id=l.account_id AND a.farm_id=l.farm_id
                WHERE a.farm_id=:farm AND a.kind IN ('CASH','BANK')
                AND (CAST(:account AS bigint) IS NULL OR a.id=:account) GROUP BY a.id ORDER BY a.name,a.id
                """,args);
    }

    private Section cashRows(Map<String,Object> args) {
        return section("Cash and bank movements","Date|Journal|Account|Description|Method|Deposit|Withdrawal|Running balance","""
                SELECT posted_on,journal,account,description,method,deposit,withdrawal,balance FROM (
                  SELECT j.posted_on,j.id AS journal,a.name AS account,j.description,j.payment_method AS method,
                    greatest(l.amount,0) AS deposit,greatest(-l.amount,0) AS withdrawal,
                    sum(l.amount) OVER (PARTITION BY a.id ORDER BY j.posted_on,j.id,l.id) AS balance,l.id AS line_id
                  FROM business_journals j JOIN business_lines l ON j.farm_id=l.farm_id AND j.id=l.journal_id
                  JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id WHERE
                """+FINANCE_SCOPE+"""
                  AND j.posted_on<=:to AND a.kind IN ('CASH','BANK') AND (CAST(:account AS bigint) IS NULL OR a.id=:account)
                ) rows WHERE posted_on>=:from ORDER BY posted_on,journal,line_id
                """,args);
    }

    private Section cashFlow(Map<String,Object> args) {
        return section("Cash flow by activity","Activity|Money in|Money out|Net movement","""
                WITH posted AS (
                    SELECT CASE WHEN coalesce(original.kind,j.kind) IN ('OPENING') THEN 'Opening balances'
                        WHEN coalesce(original.kind,j.kind)='TRANSFER' THEN 'Internal transfers'
                        WHEN coalesce(original.kind,j.kind)='ASSET_PURCHASE' THEN 'Investing'
                        WHEN coalesce(original.kind,j.kind) IN ('CAPITAL','WITHDRAWAL','LOAN_RECEIPT','LOAN_REPAYMENT') THEN 'Financing'
                        ELSE 'Operating' END AS activity,l.amount
                    FROM business_journals j JOIN business_lines l ON j.farm_id=l.farm_id AND j.id=l.journal_id
                    JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id
                    LEFT JOIN business_journals original ON original.farm_id=j.farm_id AND original.id=j.reverses_id WHERE
                """+FINANCE_SCOPE+"""
                    AND j.posted_on BETWEEN :from AND :to AND a.kind IN ('CASH','BANK')
                    AND (CAST(:account AS bigint) IS NULL OR a.id=:account)
                ) SELECT activity,sum(greatest(amount,0)) AS received,sum(greatest(-amount,0)) AS paid,sum(amount) AS net
                FROM posted GROUP BY activity ORDER BY activity
                """,args);
    }

    private Section transactions(Map<String,Object> args,String title,String classification) {
        String filter=switch(classification==null?"":classification){
            case "EXPENSE" -> " AND a.kind IN ('EXPENSE','COGS') ";
            case "PROFIT_LOSS" -> " AND a.kind IN ('INCOME','EXPENSE','COGS') ";
            case "INCOME" -> " AND a.kind='INCOME' ";
            case "LOAN" -> " AND (a.kind='LOAN' OR a.code='INTEREST') ";
            case "EQUITY" -> " AND a.kind='EQUITY' ";
            default -> " ";
        };
        return section(title,"Date|Journal|Type|Account|Description|Plantation|Reference|Debit|Credit","""
                SELECT j.posted_on,j.id AS journal,j.kind,a.name AS account,j.description,p.name AS plantation,j.reference,
                  greatest(l.amount,0) AS debit,greatest(-l.amount,0) AS credit
                FROM business_journals j JOIN business_lines l ON j.farm_id=l.farm_id AND j.id=l.journal_id
                JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id
                LEFT JOIN plantations p ON p.farm_id=j.farm_id AND p.id=j.plantation_id WHERE
                """+FINANCE_SCOPE+filter+"""
                AND j.posted_on BETWEEN :from AND :to AND (CAST(:account AS bigint) IS NULL OR a.id=:account)
                ORDER BY j.posted_on,j.id,l.id
                """,args);
    }

    private Section trial(Map<String,Object> args) {
        return section("Trial balance","Account|Type|Opening balance|Period debit|Period credit|Closing debit|Closing credit","""
                SELECT a.name,a.kind,coalesce(sum(l.amount) FILTER(WHERE j.posted_on<:from),0) AS opening,
                  coalesce(sum(l.amount) FILTER(WHERE j.posted_on>=:from AND l.amount>0),0) AS debit,
                  -coalesce(sum(l.amount) FILTER(WHERE j.posted_on>=:from AND l.amount<0),0) AS credit,
                  greatest(coalesce(sum(l.amount),0),0) AS closing_debit,greatest(-coalesce(sum(l.amount),0),0) AS closing_credit
                FROM business_journals j JOIN business_lines l ON j.farm_id=l.farm_id AND j.id=l.journal_id
                JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id WHERE
                """+FINANCE_SCOPE+"""
                AND j.posted_on<=:to GROUP BY a.id ORDER BY a.kind,a.name,a.id
                """,args);
    }

    private Section balanceSheet(Map<String,Object> args) {
        return section("Balance sheet totals","Assets|Liabilities|Owner equity|Accumulated earnings|Worker advances|Wages payable","""
                WITH posted AS (
                    SELECT a.kind,j.employee_id,l.amount FROM business_journals j
                    JOIN business_lines l ON j.farm_id=l.farm_id AND j.id=l.journal_id
                    JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id WHERE
                """+FINANCE_SCOPE+"""
                    AND j.posted_on<=:to
                ), workers AS (SELECT sum(amount) AS net FROM posted WHERE kind='WAGES_PAYABLE' GROUP BY employee_id),
                worker_totals AS (SELECT coalesce(sum(greatest(net,0)),0) AS advance,
                    coalesce(sum(greatest(-net,0)),0) AS payable FROM workers)
                SELECT coalesce(sum(amount) FILTER(WHERE kind IN ('CASH','BANK','RECEIVABLE','INVENTORY','ASSET','WORKER_ADVANCE')),0)
                    +(SELECT advance FROM worker_totals) AS assets,
                  -coalesce(sum(amount) FILTER(WHERE kind IN ('PAYABLE','LOAN')),0)+(SELECT payable FROM worker_totals) AS liabilities,
                  -coalesce(sum(amount) FILTER(WHERE kind='EQUITY'),0) AS equity,
                  -coalesce(sum(amount) FILTER(WHERE kind IN ('INCOME','EXPENSE','COGS')),0) AS retained,
                  (SELECT advance FROM worker_totals) AS advances,(SELECT payable FROM worker_totals) AS wages_payable
                FROM posted
                """,args);
    }

    private Section party(Map<String,Object> args,String type) {
        String filter=type.equals("BUYER")?"a.kind='RECEIVABLE'":"a.kind='PAYABLE'";
        String sign=type.equals("BUYER")?"1":"-1";
        return section(type.equals("BUYER")?"Buyer receivables":"Supplier payables","Contact|Opening balance|Period movement|Closing balance","""
                SELECT c.name,coalesce(sum(l.amount) FILTER(WHERE j.posted_on<:from),0)*%1$s AS opening,
                  coalesce(sum(l.amount) FILTER(WHERE j.posted_on>=:from),0)*%1$s AS net,
                  coalesce(sum(l.amount),0)*%1$s AS closing
                FROM business_journals j JOIN business_lines l ON j.farm_id=l.farm_id AND j.id=l.journal_id
                JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id
                JOIN business_contacts c ON c.farm_id=j.farm_id AND c.id=j.contact_id WHERE
                """.formatted(sign)+FINANCE_SCOPE+" AND "+filter+"""
                AND j.posted_on<=:to GROUP BY c.id ORDER BY c.name,c.id
                """,args);
    }

    private Section labourSummary(Map<String,Object> args) {
        return section(args.get("plantation")==null?"Worker balances":"Allocated worker ledger summary",
                "Worker|Opening balance|Earned wages|Net paid|Adjustments|Closing balance|Wages payable|Advances outstanding","""
                SELECT e.name,coalesce(sum(l.amount) FILTER(WHERE l.entry_date<:from),0) AS opening,
                  coalesce(sum(l.amount) FILTER(WHERE l.entry_date>=:from AND l.kind IN ('WAGE','CORRECTION')),0) AS earned,
                  -coalesce(sum(l.amount) FILTER(WHERE l.entry_date>=:from AND l.kind IN ('PAYMENT','REVERSAL')),0) AS paid,
                  coalesce(sum(l.amount) FILTER(WHERE l.entry_date>=:from AND l.kind IN ('OPENING','ADJUSTMENT')),0) AS adjustments,
                  coalesce(sum(l.amount),0) AS closing,greatest(coalesce(sum(l.amount),0),0) AS payable,
                  greatest(-coalesce(sum(l.amount),0),0) AS advances
                FROM employees e LEFT JOIN (ledger_entries l LEFT JOIN work_sessions s ON s.farm_id=l.farm_id AND s.id=l.session_id)
                  ON e.farm_id=l.farm_id AND e.id=l.employee_id AND l.entry_date<=:to
                  AND (CAST(:plantation AS bigint) IS NULL OR s.plantation_id=:plantation)
                  AND (CAST(:block AS bigint) IS NULL OR s.block_id=:block)
                WHERE e.farm_id=:farm AND (CAST(:employee AS bigint) IS NULL OR e.id=:employee)
                GROUP BY e.id ORDER BY e.name,e.id
                """,args);
    }

    private Section labourLedger(Map<String,Object> args,String title,String kind) {
        String filter="WAGE".equals(kind)?" AND kind IN ('WAGE','CORRECTION')":
                "PAYMENT".equals(kind)?" AND kind IN ('PAYMENT','REVERSAL')":"";
        return section(title,"Date|Worker|Type|Reference|Reason|Credit|Debit|Running balance","""
                SELECT entry_date,worker,kind,ref,reason,credit,debit,balance FROM (
                    SELECT l.entry_date,e.name AS worker,l.kind,
                      coalesce('Payment '||l.payment_id::text,'Session '||l.session_id::text,'Ledger '||l.id::text) AS ref,
                      l.reason,greatest(l.amount,0) AS credit,greatest(-l.amount,0) AS debit,
                      sum(l.amount) OVER(PARTITION BY e.id ORDER BY l.entry_date,l.id) AS balance,l.id
                    FROM ledger_entries l JOIN employees e ON e.farm_id=l.farm_id AND e.id=l.employee_id
                    LEFT JOIN work_sessions s ON s.farm_id=l.farm_id AND s.id=l.session_id
                    WHERE l.farm_id=:farm AND l.entry_date<=:to AND (CAST(:employee AS bigint) IS NULL OR e.id=:employee)
                    AND (CAST(:plantation AS bigint) IS NULL OR s.plantation_id=:plantation)
                    AND (CAST(:block AS bigint) IS NULL OR s.block_id=:block)
                ) rows WHERE entry_date>=:from
                """+filter+" ORDER BY entry_date,id",args);
    }

    private Section attendance(Map<String,Object> args) {
        return section("Worker attendance","Date|Worker|Status|Paid minutes|Wages","""
                SELECT a.work_date,e.name,a.status,coalesce(sum(s.paid_minutes),0) AS minutes,coalesce(sum(s.wages),0) AS wages
                FROM attendance_records a JOIN employees e ON e.farm_id=a.farm_id AND e.id=a.employee_id
                LEFT JOIN work_sessions s ON s.farm_id=a.farm_id AND s.employee_id=a.employee_id AND s.work_date=a.work_date
                WHERE a.farm_id=:farm AND a.work_date BETWEEN :from AND :to AND (CAST(:employee AS bigint) IS NULL OR e.id=:employee)
                  AND (CAST(:plantation AS bigint) IS NULL OR s.plantation_id=:plantation)
                  AND (CAST(:block AS bigint) IS NULL OR s.block_id=:block)
                GROUP BY a.work_date,e.id,a.status ORDER BY a.work_date,e.name,e.id
                """,args);
    }

    private Section advances(Map<String,Object> args) {
        return section("Worker advances issued","Date|Worker|Payment|Method|Amount paid|Advance issued|Reversed","""
                SELECT p.payment_date,e.name,p.id,p.method,p.amount,p.advance_amount,
                  EXISTS(SELECT 1 FROM ledger_entries l WHERE l.payment_id=p.id AND l.kind='REVERSAL' AND l.entry_date<=:to) AS reversed
                FROM payments p JOIN employees e ON e.farm_id=p.farm_id AND e.id=p.employee_id
                WHERE p.farm_id=:farm AND p.payment_date BETWEEN :from AND :to AND p.advance_amount>0
                AND (CAST(:employee AS bigint) IS NULL OR e.id=:employee) AND CAST(:plantation AS bigint) IS NULL ORDER BY p.payment_date,p.id
                """,args);
    }

    private Section payroll(Map<String,Object> args) {
        return section("Approved payroll","Date|Payroll run|Worker|Payroll period|Approved wages","""
                SELECT l.entry_date,r.id,e.name,r.from_date::text||' – '||r.to_date::text AS period,sum(l.amount) AS wages
                FROM payroll_items i JOIN payroll_runs r ON r.farm_id=i.farm_id AND r.id=i.run_id
                JOIN ledger_entries l ON l.farm_id=i.farm_id AND l.id=i.entry_id
                JOIN employees e ON e.farm_id=i.farm_id AND e.id=i.employee_id
                LEFT JOIN work_sessions s ON s.farm_id=l.farm_id AND s.id=l.session_id
                WHERE i.farm_id=:farm AND l.entry_date BETWEEN :from AND :to AND (CAST(:employee AS bigint) IS NULL OR e.id=:employee)
                AND (CAST(:plantation AS bigint) IS NULL OR s.plantation_id=:plantation)
                AND (CAST(:block AS bigint) IS NULL OR s.block_id=:block)
                GROUP BY l.entry_date,r.id,e.id ORDER BY l.entry_date,r.id,e.id
                """,args);
    }

    private Section equipment(Map<String,Object> args) {
        return section("Equipment acquisition and service","Date|Asset|Type|Plantation|Description|Amount|Journal","""
                SELECT date,asset,kind,plantation,description,amount,journal FROM (
                    SELECT a.acquired_on AS date,a.name AS asset,'Acquisition' AS kind,p.name AS plantation,a.category AS description,
                        a.cost AS amount,a.journal_id AS journal,a.id FROM plantation_assets a
                    LEFT JOIN plantations p ON p.farm_id=a.farm_id AND p.id=a.plantation_id
                    WHERE a.farm_id=:farm AND (CAST(:plantation AS bigint) IS NULL OR a.plantation_id=:plantation)
                    UNION ALL
                    SELECT s.serviced_on,a.name,'Service',p.name,s.description,s.cost,s.journal_id,s.id FROM asset_services s
                    JOIN plantation_assets a ON a.farm_id=s.farm_id AND a.id=s.asset_id
                    LEFT JOIN plantations p ON p.farm_id=a.farm_id AND p.id=a.plantation_id
                    WHERE s.farm_id=:farm AND (CAST(:plantation AS bigint) IS NULL OR a.plantation_id=:plantation)
                ) entries WHERE date BETWEEN :from AND :to AND CAST(:block AS bigint) IS NULL ORDER BY date,kind,id
                """,args);
    }

    private Section observations(Map<String,Object> args) {
        return section("Field and market records","Date|Type|Title|Plantation|Block|Measured value|Unit|Source|Notes","""
                SELECT o.observed_on,o.kind,o.title,p.name AS plantation,b.name AS block,o.measured,o.unit,o.source,o.notes
                FROM farm_observations o LEFT JOIN plantations p ON p.farm_id=o.farm_id AND p.id=o.plantation_id
                LEFT JOIN plantation_blocks b ON b.farm_id=o.farm_id AND b.plantation_id=o.plantation_id AND b.id=o.block_id
                WHERE o.farm_id=:farm AND o.observed_on BETWEEN :from AND :to
                    AND (CAST(:plantation AS bigint) IS NULL OR o.plantation_id=:plantation)
                    AND (CAST(:block AS bigint) IS NULL OR o.block_id=:block) ORDER BY o.observed_on,o.id
                """,args);
    }

    private Section budgets(Map<String,Object> args) {
        return section("Budget utilization","Budget|From date|To date|Allocated budget|Actual expenses|Remaining balance","""
                WITH usage AS (
                    SELECT b.id,b.name,b.from_date,b.to_date,b.amount,coalesce((
                        SELECT sum(l.amount) FROM business_lines l
                        JOIN business_accounts a ON a.farm_id=l.farm_id AND a.id=l.account_id
                        JOIN business_journals j ON j.farm_id=l.farm_id AND j.id=l.journal_id
                        WHERE l.farm_id=b.farm_id AND a.kind IN ('EXPENSE','COGS')
                        AND j.posted_on BETWEEN b.from_date AND least(b.to_date,:to)
                        AND (b.plantation_id IS NULL OR j.plantation_id=b.plantation_id)
                        AND (b.account_id IS NULL OR l.account_id=b.account_id)
                    ),0) AS actual FROM business_budgets b WHERE b.farm_id=:farm AND b.from_date<=:to AND b.to_date>=:from
                    AND (CAST(:plantation AS bigint) IS NULL OR b.plantation_id=:plantation)
                    AND CAST(:block AS bigint) IS NULL
                ) SELECT name,from_date,to_date,amount,actual,amount-actual AS remaining FROM usage ORDER BY to_date,id
                """,args);
    }

    private Section stockSummary(Map<String,Object> args) {
        return section("Stock balances","Item|Warehouse|Unit|Opening quantity|In|Out|Closing quantity|Value","""
                SELECT i.name AS item,w.name AS warehouse,i.unit,
                  coalesce(sum(m.quantity) FILTER(WHERE s.posted_on<:from),0) AS opening,
                  coalesce(sum(m.quantity) FILTER(WHERE s.posted_on>=:from AND m.quantity>0),0) AS incoming,
                  -coalesce(sum(m.quantity) FILTER(WHERE s.posted_on>=:from AND m.quantity<0),0) AS outgoing,
                  sum(m.quantity) AS closing,sum(m.value) AS value
                FROM stock_operations s JOIN stock_moves m ON m.farm_id=s.farm_id AND m.operation_id=s.id
                JOIN stock_items i ON i.farm_id=m.farm_id AND i.id=m.item_id JOIN stock_warehouses w ON w.farm_id=m.farm_id AND w.id=m.warehouse_id
                WHERE
                """+STOCK_SCOPE+"""
                AND s.posted_on<=:to GROUP BY i.id,w.id ORDER BY i.name,w.name,i.id,w.id
                """,args);
    }

    private Section stockRows(Map<String,Object> args,String title,String kind) {
        if(kind!=null) args=new HashMap<>(args);
        if(kind!=null) args.put("operationKind",kind);
        return section(title,"Date|Operation|Type|Item|Warehouse|Batch|In|Out|Running quantity|Value","""
                SELECT posted_on,operation,kind,item,warehouse,batch,incoming,outgoing,balance,value FROM (
                SELECT s.posted_on,s.id AS operation,s.kind,coalesce(o.kind,s.kind) AS original_kind,
                  i.name||' ('||i.unit||')' AS item,w.name AS warehouse,s.batch,
                  greatest(m.quantity,0) AS incoming,greatest(-m.quantity,0) AS outgoing,
                  sum(m.quantity) OVER(PARTITION BY i.id,w.id ORDER BY s.posted_on,s.id,m.id) AS balance,m.value,m.id
                FROM stock_operations s JOIN stock_moves m ON m.farm_id=s.farm_id AND m.operation_id=s.id
                JOIN stock_items i ON i.farm_id=m.farm_id AND i.id=m.item_id JOIN stock_warehouses w ON w.farm_id=m.farm_id AND w.id=m.warehouse_id
                LEFT JOIN stock_operations o ON o.farm_id=s.farm_id AND o.id=s.reverses_id WHERE
                """+STOCK_SCOPE+" AND s.posted_on<=:to ) rows WHERE posted_on>=:from "
                +(kind==null?"":" AND original_kind=:operationKind ")+" ORDER BY posted_on,operation,id",args);
    }
}
