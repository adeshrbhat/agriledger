package com.agriledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import java.net.URI;
import java.net.http.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class LedgerIntegrationTest {
    private static final String OWNER_PASSWORD = "owner-integration-only-2026";
    private static final String SUPERVISOR_PASSWORD = "supervisor-integration-only";
    private static final String TEST_URL = System.getenv("AGRILEDGER_TEST_DB_URL");
    private static final boolean USE_CONTAINER = Boolean.parseBoolean(System.getenv("AGRILEDGER_TESTCONTAINERS"));
    private static PostgreSQLContainer postgres;
    private static final LocalDate DAY = LocalDate.of(2020,6,10);
    private static final JsonMapper JSON = new JsonMapper();
    private final HttpClient http = HttpClient.newHttpClient();
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired BCryptPasswordEncoder passwords;

    @BeforeAll
    static void database() {
        assumeTrue(TEST_URL != null || USE_CONTAINER, "Set AGRILEDGER_TEST_DB_URL or AGRILEDGER_TESTCONTAINERS=true.");
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry properties) {
        if (TEST_URL == null && USE_CONTAINER) {
            postgres = new PostgreSQLContainer("postgres:17.12-alpine");
            postgres.start();
        }
        properties.add("spring.datasource.url", () -> postgres == null ? TEST_URL : postgres.getJdbcUrl());
        properties.add("spring.datasource.username", () -> postgres == null ? System.getenv("AGRILEDGER_TEST_DB_USER") : postgres.getUsername());
        properties.add("spring.datasource.password", () -> postgres == null ? System.getenv("AGRILEDGER_TEST_DB_PASSWORD") : postgres.getPassword());
        properties.add("app.jwt-secret", () -> "test-jwt-secret-for-integration-1234567890");
        properties.add("app.analytics-key", () -> "local-integration-key-4567890");
        properties.add("app.owner-password", () -> OWNER_PASSWORD);
        properties.add("app.supervisor-password", () -> SUPERVISOR_PASSWORD);
    }

    @AfterAll
    static void stopContainer() { if (postgres != null) postgres.stop(); }

    @Test
    void rameshWorkflowPreservesRatesAndOnePaymentPerKey() throws Exception {
        String owner = login("owner",OWNER_PASSWORD);
        long worker = worker(owner,"Ramesh "+unique());
        long irrigation = task(owner,"Irrigation "+unique(),"70.00");
        long harvesting = task(owner,"Harvest "+unique(),"100.00");
        long general = task(owner,"Maintenance "+unique(),null);
        rate(owner,worker,irrigation,DAY,"80.00");
        rate(owner,worker,harvesting,DAY,"120.00");
        assertMoney(session(owner,worker,irrigation,DAY,"08:00","11:00"),"wages","240.00");
        assertMoney(session(owner,worker,harvesting,DAY,"11:00","16:00"),"wages","600.00");
        assertMoney(session(owner,worker,general,DAY.plusDays(1),"08:00","14:00"),"wages","360.00");
        assertMoney(balance(owner,worker),"earned","1200.00");
        pay(owner,worker,"500","CASH",unique(),false,null).json(200);
        assertMoney(balance(owner,worker),"balance","700.00");
        var key = unique();
        var paid = pay(owner,worker,"200","UPI",key,false,null).json(200);
        assertThat(pay(owner,worker,"200.00","UPI",key,false,null).json(200).get("id").asLong()).isEqualTo(paid.get("id").asLong());
        pay(owner,worker,"201","UPI",key,false,null).json(409);
        assertMoney(balance(owner,worker),"balance","500.00");
        rate(owner,worker,harvesting,DAY.plusDays(2),"150.00");
        assertMoney(balance(owner,worker),"earned","1200.00");
        assertMoney(session(owner,worker,harvesting,DAY.plusDays(2),"08:00","10:00"),"wages","300.00");
        assertMoney(balance(owner,worker),"balance","800.00");
        var statement = call("GET","/employees/"+worker+"/ledger",owner,null,null).json(200);
        assertThat(statement.size()).isEqualTo(6);
        assertMoney(statement.get(0),"balance","800.00");
        var report = call("GET","/reports/employee/"+worker+"/statement",owner,null,null);
        assertThat(report.status).isEqualTo(200);
        assertThat(report.body).contains("\"800.00\"");
        assertThat(call("GET","/dashboard/summary",owner,null,null).json(200).get("outstanding").decimalValue())
                .isGreaterThanOrEqualTo(new java.math.BigDecimal("800"));
    }

    @Test
    void concurrentPaymentsCannotSilentlyCreateAnAdvance() throws Exception {
        String owner = login("owner",OWNER_PASSWORD);
        long worker = worker(owner,"Concurrency "+unique());
        opening(owner,worker,"100.00");
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var gate = new CountDownLatch(1);
            Callable<Integer> payment = () -> { gate.await(); return pay(owner,worker,"70","UPI",unique(),false,null).status; };
            var first = executor.submit(payment);
            var second = executor.submit(payment);
            gate.countDown();
            assertThat(List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
        }
        assertMoney(balance(owner,worker),"balance","30.00");
        pay(owner,worker,"50","CASH",unique(),true,"19.99").json(409);
        assertMoney(pay(owner,worker,"50","CASH",unique(),true,"20.00").json(200),"advance_amount","20.00");
        assertMoney(balance(owner,worker),"balance","-20.00");
    }

    @Test
    void authorizedReversalIsAppendOnlyAndFullPaymentCanSettleBalance() throws Exception {
        String owner = login("owner",OWNER_PASSWORD);
        String supervisor = login("supervisor",SUPERVISOR_PASSWORD);
        long worker = worker(owner,"Reversal "+unique());
        opening(owner,worker,"100.00");
        long payment = pay(owner,worker,"100","CASH",unique(),false,null).json(200).get("id").asLong();
        assertMoney(balance(owner,worker),"balance","0.00");
        call("POST","/payments/"+payment+"/reverse",supervisor,Map.of("reason","Incorrect transfer entry"),null).json(403);
        call("POST","/payments/"+payment+"/reverse",owner,Map.of("reason","Incorrect transfer entry"),null).json(200);
        call("POST","/payments/"+payment+"/reverse",owner,Map.of("reason","Repeated request"),null).json(409);
        assertMoney(balance(owner,worker),"balance","100.00");
        var statement = call("GET","/employees/"+worker+"/ledger",owner,null,null).json(200);
        assertThat(statement.size()).isEqualTo(3);
        assertThat(statement.get(0).get("kind").asString()).isEqualTo("REVERSAL");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            db.update("UPDATE ledger_entries SET amount=0 WHERE employee_id=?",worker))
            .hasMessageContaining("append-only");
    }

    @Test
    void bulkRollbackOverlapAndSessionRetry() throws Exception {
        String owner = login("owner",OWNER_PASSWORD);
        String supervisor = login("supervisor",SUPERVISOR_PASSWORD);
        long worker = worker(owner,"Attendance "+unique());
        long task = task(owner,"Task fallback "+unique(),"72.00");
        var first = work(worker,task,DAY,"08:00","09:00");
        var overlap = work(worker,task,DAY,"08:30","09:30");
        call("POST","/attendance/bulk",supervisor,Map.of("sessions", List.of(first,overlap)),null).json(409);
        assertMoney(balance(owner,worker),"earned","0.00");
        var saved = call("POST","/work-sessions",supervisor,first,null).json(200);
        assertThat(saved.has("wages")).isFalse();
        assertThat(call("POST","/work-sessions",supervisor,first,null).json(200).get("id").asLong()).isEqualTo(saved.get("id").asLong());
        assertMoney(balance(owner,worker),"earned","72.00");
        call("POST","/work-sessions/"+saved.get("id").asLong()+"/corrections",owner,
                Map.of("start","08:00","end","09:30","breakMinutes",15,"reason","Verified time sheet"),null).json(200);
        assertMoney(balance(owner,worker),"earned","90.00");
        call("GET","/employees/"+worker+"/ledger",supervisor,null,null).json(403);
    }

    @Test
    void attendanceCanMoveAndEmployeeCanBeRemovedWithHistory() throws Exception {
        String owner = login("owner",OWNER_PASSWORD);
        String supervisor = login("supervisor",SUPERVISOR_PASSWORD);
        long worker = worker(owner,"Moved session "+unique());
        long originalTask = task(owner,"First task "+unique(),"60");
        long newTask = task(owner,"Corrected task "+unique(),"90");
        long sessionId = session(owner,worker,originalTask,DAY,"08:00","10:00").get("id").asLong();
        var employee = "/employees/"+worker;
        call("PATCH",employee+"/status",supervisor,Map.of("active",false),null).json(403);
        call("PATCH",employee+"/status",owner,Map.of("active",false),null).json(200);
        assertThat(call("GET",employee,owner,null,null).json(200).get("active").asBoolean()).isFalse();
        call("POST","/work-sessions",owner,work(worker,originalTask,DAY,"10:00","11:00"),null).json(409);

        String movedDate = DAY.plusDays(1).toString();
        var correction = Map.of("date",movedDate,"taskId",newTask,"start","09:00","end","11:00",
                "breakMinutes",0,"notes","Edited task","reason","Wrong day in the register");
        String path = "/work-sessions/"+sessionId+"/corrections";
        call("POST",path,supervisor,correction,null).json(403);
        var result = call("POST",path,owner,correction,null).json(200);
        assertThat(result.get("work_date").asString()).isEqualTo(movedDate);
        assertThat(result.get("task_id").asLong()).isEqualTo(newTask);
        assertThat(result.get("notes").asString()).isEqualTo("Edited task");
        assertMoney(result,"wages","180.00");
        call("POST",path,owner,correction,null).json(200);
        assertMoney(balance(owner,worker),"earned","180.00");
        var statement = call("GET",employee+"/ledger",owner,null,null).json(200);
        assertThat(statement.size()).isEqualTo(3);
        assertThat(statement.get(0).get("entry_date").asString()).isEqualTo(movedDate);
        assertMoney(statement.get(1),"amount","-120.00");
        var days = call("GET","/attendance?from="+DAY+"&to="+movedDate+"&employeeId="+worker,owner,null,null).json(200);
        assertThat(days.size()).isEqualTo(1);
        assertThat(days.get(0).get("work_date").asString()).isEqualTo(movedDate);

        var restored = call("PATCH",employee+"/status",owner,Map.of("active",true),null).json(200);
        assertThat(restored.get("active").asBoolean()).isTrue();
        call("PUT","/attendance/status",owner,Map.of("employeeId",worker,"date",movedDate,"status","PRESENT"),null).json(200);
        var movedAgain = new HashMap<>(correction);
        movedAgain.put("date",DAY.plusDays(2).toString());
        call("POST",path,owner,movedAgain,null).json(200);
        assertThat(call("GET","/attendance?from="+movedDate+"&to="+movedDate+"&employeeId="+worker,
                owner,null,null).json(200).size()).isEqualTo(1);
    }

    @Test
    void paymentCorrectionLinksReceiptsAndRechecksAdvanceWithoutDoublePosting() throws Exception {
        String owner = login("owner",OWNER_PASSWORD);
        String supervisor = login("supervisor",SUPERVISOR_PASSWORD);
        long worker = worker(owner,"Payment correction "+unique());
        opening(owner,worker,"100");
        long original = pay(owner,worker,"100","CASH",unique(),false,null).json(200).get("id").asLong();
        String date = DAY.plusDays(4).toString();
        String route = "/payments/"+original;
        var preview = call("GET",route+"/correction-preview?date="+date,owner,null,null).json(200);
        assertMoney(preview,"available","100");
        var payment = new HashMap<String,Object>(Map.of("employeeId",worker,"amount","130.00","date",date,
                "method","UPI","reference","Corrected reference"));
        var edit = Map.of("payment",payment,"reason","Incorrect amount and method");
        String key = unique();
        call("POST",route+"/corrections",supervisor,edit,key).json(403);
        call("POST",route+"/corrections",owner,edit,key).json(409);
        assertThat(call("GET",route,owner,null,null).json(200).get("reversed").asBoolean()).isFalse();
        assertMoney(balance(owner,worker),"balance","0");

        payment.put("confirmAdvance",true);
        payment.put("approvedAdvanceAmount","30.00");
        var replacement = call("POST",route+"/corrections",owner,edit,key).json(200);
        assertThat(replacement.get("corrects_payment_id").asLong()).isEqualTo(original);
        assertMoney(replacement,"advance_amount","30");
        long replacementId = replacement.get("id").asLong();
        assertThat(call("POST",route+"/corrections",owner,edit,key).json(200).get("id").asLong()).isEqualTo(replacementId);
        call("POST",route+"/corrections",owner,edit,unique()).json(409);
        assertThat(call("GET",route,owner,null,null).json(200).get("corrected_by").asLong()).isEqualTo(replacementId);
        assertMoney(balance(owner,worker),"balance","-30");
        var statement = call("GET","/employees/"+worker+"/ledger",owner,null,null).json(200);
        assertThat(statement.size()).isEqualTo(4);
        assertThat(statement.get(1).get("kind").asString()).isEqualTo("REVERSAL");
        assertThat(statement.get(1).get("entry_date").asString()).isEqualTo(DAY.plusDays(3).toString());
    }

    @Test
    void farmIsolationAndRevocableLogin() throws Exception {
        String owner = login("owner",OWNER_PASSWORD);
        long worker = worker(owner,"Private worker "+unique());
        long farm=db.queryForObject("INSERT INTO farms(name) VALUES (?) RETURNING id",Long.class,"Other test farm");
        if (farm == 1) throw new IllegalStateException("Farm identity sequence is out of sync.");
        String otherName="owner-"+unique();
        db.update("INSERT INTO users(farm_id,username,password_hash,role) VALUES (?,?,?,'OWNER')",
                farm,otherName,passwords.encode(OWNER_PASSWORD));
        String other=login(otherName,OWNER_PASSWORD);
        call("GET","/employees/"+worker,other,null,null).json(404);
        call("GET","/employees/"+worker+"/balance",other,null,null).json(404);
        assertThat(call("POST","/auth/logout",other,null,null).status).isEqualTo(204);
        assertThat(call("GET","/employees",other,null,null).status).isEqualTo(401);
        call("POST","/auth/login",null,Map.of("username","missing","password","incorrect"),null).json(401);
    }

    @Test
    void plantationFinanceBalancesAndStatementsUseInclusiveDates() throws Exception {
        String owner=login("owner",OWNER_PASSWORD);
        String supervisor=login("supervisor",SUPERVISOR_PASSWORD);
        var accounts=call("GET","/business/accounts",owner,null,null).json(200);
        long cash=code(accounts,"CASH"), income=code(accounts,"OTHER_INCOME"), expenses=code(accounts,"OPERATIONS");
        long bank=business(owner,"/accounts",Map.of("name","Bank "+unique(),"kind","BANK","lastDigits","1234")).get("id").asLong();
        var firstDay=DAY.minusYears(5);
        var next=firstDay.plusDays(1).toString();
        business(owner,"/transactions",Map.of("date",firstDay.toString(),"kind","OPENING","accountId",cash,"amount","1000"));
        var entry=new HashMap<>(Map.<String,Object>of("date",next,"kind","INCOME","accountId",cash,"otherAccountId",income,"amount","200","requestKey",unique()));
        var first=call("POST","/business/transactions",owner,entry,null).json(200).get("id").asLong();
        assertThat(call("POST","/business/transactions",owner,entry,null).json(200).get("id").asLong()).isEqualTo(first);
        business(owner,"/transactions",Map.of("date",next,"kind","EXPENSE","accountId",cash,"otherAccountId",expenses,"amount","50"));
        business(owner,"/transactions",Map.of("date",next,"kind","TRANSFER","accountId",cash,"otherAccountId",bank,"amount","100"));
        long supplier=business(owner,"/contacts",Map.of("name","Supplier "+unique(),"kind","SUPPLIER")).get("id").asLong();
        long invoice=business(owner,"/transactions",Map.of("date",next,"kind","CREDIT_EXPENSE","otherAccountId",expenses,"amount","120","contactId",supplier)).get("id").asLong();
        business(owner,"/transactions",Map.of("date",next,"kind","SETTLE","accountId",cash,"documentId",invoice,"amount","20"));
        var overview=call("GET","/business/overview?from="+next+"&to="+next,owner,null,null).json(200);
        assertMoney(overview,"income","200"); assertMoney(overview,"payable","100");
        assertMoney(overview,"profit","30");
        var filters=Map.of("from",next,"to",next,"modules",List.of("CASH_BANK"),"accountId",cash);
        call("POST","/business/statements/preview",supervisor,filters,null).json(403);
        var snapshot=call("POST","/business/statements/preview",owner,filters,null).json(200);
        var totals=snapshot.get("sections").get(0).get("rows").get(0);
        assertThat(totals.get(1).decimalValue()).isEqualByComparingTo("1000");
        assertThat(totals.get(5).decimalValue()).isEqualByComparingTo("1030");
        assertThat(snapshot.get("sections").get(1).get("count").asInt()).isEqualTo(4);
        var journalCount=db.queryForObject("SELECT count(*) FROM (SELECT journal_id FROM business_lines GROUP BY journal_id HAVING sum(amount)<>0) bad",Long.class);
        assertThat(journalCount).isZero();
    }

    @Test
    void confirmedExpenseBatchIsAtomicAndSafeToRetry() throws Exception {
        String owner=login("owner",OWNER_PASSWORD);
        var accounts=call("GET","/business/accounts",owner,null,null).json(200);
        long cash=code(accounts,"CASH");
        var fertilizer=Map.of("requestKey",unique(),"date",DAY,"kind","EXPENSE","amount","1000.25",
                "accountId",cash,"otherAccountId",code(accounts,"OPERATIONS"),"description","Fertilizer spraying");
        var labour=Map.of("requestKey",unique(),"date",DAY,"kind","EXPENSE","amount","1000",
                "accountId",cash,"otherAccountId",code(accounts,"LABOUR"),"description","Spraying labour");
        var invalid=new HashMap<>(labour);
        invalid.put("otherAccountId",cash);
        String path="/business/expenses/batch";
        call("POST",path,owner,Map.of("entries",List.of(fertilizer,invalid)),null).json(400);
        assertThat(db.queryForObject("SELECT count(*) FROM business_journals WHERE request_key=?",Long.class,
                UUID.fromString((String)fertilizer.get("requestKey")))).isZero();

        var batch=Map.of("entries",List.of(fertilizer,labour));
        var saved=call("POST",path,owner,batch,null).json(200);
        assertThat(saved.size()).isEqualTo(2);
        assertThat(saved.get(0).get("id")).isNotEqualTo(saved.get(1).get("id"));
        assertThat(call("POST",path,owner,batch,null).json(200)).isEqualTo(saved);
        assertThat(db.queryForObject("SELECT sum(amount) FROM business_lines WHERE account_id=? AND journal_id IN (?,?)",
                java.math.BigDecimal.class,cash,saved.get(0).get("id").asLong(),saved.get(1).get("id").asLong()))
                .isEqualByComparingTo("-2000.25");
    }

    @Test
    void stockMovesConserveValueAndRejectConcurrentOverissue() throws Exception {
        String owner=login("owner",OWNER_PASSWORD);
        var warehouse=business(owner,"/inventory/warehouses",Map.of("name","Source "+unique())).get("id").asLong();
        var destination=business(owner,"/inventory/warehouses",Map.of("name","Store "+unique())).get("id").asLong();
        long item=stockItem(owner,"INPUT");
        long cash=code(call("GET","/business/accounts",owner,null,null).json(200),"CASH");
        var date=DAY.toString();
        business(owner,"/inventory/operations",Map.of("kind","PURCHASE","itemId",item,"warehouseId",warehouse,
                "quantity","10","amount","100","cashAccountId",cash,"date",date));
        business(owner,"/inventory/operations",Map.of("kind","TRANSFER","itemId",item,"warehouseId",warehouse,
                "destinationId",destination,"quantity","3","date",date));
        try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
            Callable<Integer> move=()->call("POST","/business/inventory/operations",owner,Map.of("kind","CONSUME","itemId",item,
                    "warehouseId",warehouse,"quantity","4","date",date,"requestKey",unique()),null).status;
            var first=executor.submit(move); var second=executor.submit(move);
            assertThat(List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
        }
        assertThat(db.queryForObject("SELECT sum(quantity) FROM stock_moves WHERE item_id=?",java.math.BigDecimal.class,item)).isEqualByComparingTo("6");
        assertThat(db.queryForObject("SELECT sum(value) FROM stock_moves WHERE item_id=?",java.math.BigDecimal.class,item)).isEqualByComparingTo("60");

        long plant=business(owner,"/plantations",Map.of("name","Estate "+unique(),"area","2.5","unit","ACRE")).get("id").asLong();
        long raw=stockItem(owner,"RAW"), finished=stockItem(owner,"FINISHED");
        business(owner,"/inventory/operations",Map.of("kind","HARVEST","itemId",raw,"warehouseId",warehouse,
                "quantity","8","date",date,"scope",Map.of("plantationId",plant)));
        business(owner,"/inventory/operations",Map.of("kind","PROCESS","itemId",raw,"warehouseId",warehouse,
                "quantity","8","outputItemId",finished,"outputQuantity","4","amount","20","cashAccountId",cash,"date",date));
        var sale=business(owner,"/inventory/operations",Map.of("kind","SALE","itemId",finished,"warehouseId",warehouse,
                "quantity","2","amount","100","cashAccountId",cash,"date",date));
        assertThat(db.queryForObject("SELECT sum(value) FROM stock_moves WHERE item_id=?",java.math.BigDecimal.class,finished)).isEqualByComparingTo("10");
        business(owner,"/inventory/operations/"+sale.get("id").asLong()+"/reverse",Map.of("date",date,"reason","Corrected sale"));
        assertThat(db.queryForObject("SELECT sum(value) FROM stock_moves WHERE item_id=?",java.math.BigDecimal.class,finished)).isEqualByComparingTo("20");
    }

    @Test
    void payrollApprovalDoesNotDoubleBookAttendanceOrSettlement() throws Exception {
        String owner=login("owner",OWNER_PASSWORD);
        long worker=worker(owner,"Payroll worker "+unique()), task=task(owner,"Payroll task "+unique(),"100");
        session(owner,worker,task,DAY,"08:00","09:00");
        String from=DAY.toString();
        var key=unique();
        var input=Map.of("from",from,"to",from,"requestKey",key);
        assertThat(call("GET","/business/payroll/preview?from="+from+"&to="+from,owner,null,null).json(200).size()).isPositive();
        long approved=call("POST","/business/payroll/approve",owner,input,null).json(200).get("id").asLong();
        assertThat(call("POST","/business/payroll/approve",owner,input,null).json(200).get("id").asLong()).isEqualTo(approved);
        long cash=code(call("GET","/business/accounts",owner,null,null).json(200),"CASH");
        call("POST","/payments",owner,Map.of("employeeId",worker,"date",from,"amount","60","method","CASH","businessAccountId",cash),unique()).json(200);
        assertMoney(balance(owner,worker),"balance","40");
        assertThat(db.queryForObject("SELECT count(*) FROM business_journals WHERE employee_id=?",Long.class,worker)).isEqualTo(2);
        assertThat(db.queryForObject("""
                SELECT sum(l.amount) FROM business_lines l JOIN business_journals j ON j.id=l.journal_id AND j.farm_id=l.farm_id
                WHERE j.employee_id=? AND l.account_id=?
                """,java.math.BigDecimal.class,worker,cash)).isEqualByComparingTo("-60");
    }

    private JsonNode business(String token,String path,Map<String,Object> body) throws Exception {
        var data=new HashMap<>(body);
        data.putIfAbsent("requestKey",unique());
        return call("POST","/business"+path,token,data,null).json(200);
    }

    private long stockItem(String owner,String kind) throws Exception {
        return business(owner,"/inventory/items",Map.of("name","Item "+unique(),"sku",unique(),"category","QA","kind",kind,
                "unit","kg","reorderLevel","1")).get("id").asLong();
    }

    private long code(JsonNode accounts,String code) {
        for(var account:accounts) if(code.equals(account.get("code").asString())) return account.get("id").asLong();
        throw new IllegalStateException("Missing account "+code);
    }

    private long worker(String token,String name) throws Exception {
        return call("POST","/employees",token,Map.of("name",name,"joiningDate",DAY.minusDays(1).toString(),"defaultRate","60.00"),null)
                .json(200).get("id").asLong();
    }

    private long task(String token,String name,String rate) throws Exception {
        var body = new HashMap<String,Object>();
        body.put("name",name);
        body.put("defaultRate",rate);
        return call("POST","/tasks",token,body,null).json(200).get("id").asLong();
    }

    private void rate(String token,long worker,long task,LocalDate date,String value) throws Exception {
        call("POST","/employees/"+worker+"/wage-rates",token,Map.of("taskId",task,"effectiveDate",date.toString(),"rate",value),null).json(200);
    }

    private JsonNode session(String token,long worker,long task,LocalDate date,String start,String end) throws Exception {
        return call("POST","/work-sessions",token,work(worker,task,date,start,end),null).json(200);
    }

    private Map<String,Object> work(long worker,long task,LocalDate date,String start,String end) {
        return Map.of("employeeId",worker,"taskId",task,"date",date.toString(),"start",start,"end",end,"breakMinutes",0,"requestKey",unique());
    }

    private Result pay(String token,long worker,String amount,String method,String key,boolean confirm,String advance) throws Exception {
        var values = new HashMap<String,Object>(Map.of("employeeId",worker,"amount",amount,"date",DAY.plusDays(3).toString(),
                "method",method,"confirmAdvance",confirm));
        if (advance != null) values.put("approvedAdvanceAmount",advance);
        return call("POST","/payments",token,values,key);
    }

    private void opening(String token,long worker,String amount) throws Exception {
        call("POST","/employees/"+worker+"/ledger/adjustments",token,
                Map.of("date",DAY.toString(),"amount",amount,"opening",true,"reason","Opening amount from notebook","requestKey",unique()),null).json(200);
    }

    private JsonNode balance(String token,long worker) throws Exception {
        return call("GET","/employees/"+worker+"/balance",token,null,null).json(200);
    }

    private void assertMoney(JsonNode object,String key,String expected) {
        assertThat(object.get(key).decimalValue()).isEqualByComparingTo(expected);
    }
    private String unique() { return UUID.randomUUID().toString(); }

    private String login(String username,String password) throws Exception {
        return call("POST","/auth/login",null,Map.of("username",username,"password",password),null)
                .json(200).get("accessToken").asString();
    }

    private Result call(String method,String path,String token,Object body,String key) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1"+path));
        if (token != null) request.header("Authorization","Bearer "+token);
        if (key != null) request.header("Idempotency-Key",key);
        if (body != null) request.header("Content-Type","application/json");
        request.method(method,body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        var result = http.send(request.build(),HttpResponse.BodyHandlers.ofString());
        return new Result(result.statusCode(),result.body());
    }

    record Result(int status,String body) {
        JsonNode json(int expected) {
            assertThat(status).as("HTTP response: %s",body).isEqualTo(expected);
            return JSON.readTree(body);
        }
    }
}
