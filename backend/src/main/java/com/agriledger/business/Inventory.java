package com.agriledger.business;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.common.*;
import com.agriledger.security.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/business/inventory")
public class Inventory {
    private static final BigDecimal ZERO=new BigDecimal("0.00");
    private final Finance finance;
    private final Database db;
    private final Audit audit;
    public Inventory(Finance finance,Database db,Audit audit) { this.finance=finance; this.db=db; this.audit=audit; }

    public enum Kind { OPENING,PURCHASE,CONSUME,TRANSFER,HARVEST,PROCESS,SALE,LOSS }
    public enum ItemKind { INPUT,CONSUMABLE,RAW,FINISHED }
    record Item(@NotBlank @Size(max=120) String name,@NotBlank @Size(max=60) String sku,@NotBlank @Size(max=80) String category,
                @NotNull ItemKind kind,@NotBlank @Size(max=30) String unit,
                @NotNull @PositiveOrZero @Digits(integer=12,fraction=3) BigDecimal reorderLevel) {}
    record Warehouse(@NotBlank @Size(max=120) String name,@Positive Long plantationId) {}
    record Operation(@NotNull UUID requestKey,@NotNull LocalDate date,@NotNull Kind kind,
                     @Positive long itemId,@Positive long warehouseId,@Positive Long outputItemId,@Positive Long destinationId,
                     @NotNull @Positive @Digits(integer=12,fraction=3) BigDecimal quantity,
                     @Positive @Digits(integer=12,fraction=3) BigDecimal outputQuantity,
                     @PositiveOrZero @Digits(integer=14,fraction=2) BigDecimal amount,
                     @Positive Long cashAccountId,@Positive Long contactId,boolean credit,
                     @Valid Finance.Scope scope,@Size(max=500) String description,@Size(max=120) String reference,
                     @Size(max=80) String batch,LocalDate expiresOn,LocalDate dueDate,Finance.Method paymentMethod) {}
    record Reversal(@NotNull UUID requestKey,@NotNull LocalDate date,@NotBlank @Size(max=500) String reason) {}
    record Movement(long item,long warehouse,BigDecimal quantity,BigDecimal value) {}

    @GetMapping("/items")
    public List<Map<String,Object>> items(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("""
                SELECT i.id,i.name,i.sku,i.unit,i.kind,i.category,i.reorder_level,
                       coalesce(sum(m.quantity),0) AS quantity,coalesce(sum(m.value),0) AS value
                FROM stock_items i LEFT JOIN stock_moves m ON m.farm_id=i.farm_id AND m.item_id=i.id
                WHERE i.farm_id=? GROUP BY i.id ORDER BY i.name,i.id
                """,actor.farm());
    }

    @PostMapping("/items")
    @Transactional
    public Map<String,Object> item(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Item input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var row=db.one("""
                INSERT INTO stock_items(farm_id,name,sku,category,kind,unit,reorder_level)
                VALUES (?,?,?,?,?,?,?) RETURNING id,name,sku,unit
                """,actor.farm(),clean(input.name()),clean(input.sku()).toUpperCase(Locale.ROOT),clean(input.category()),
                input.kind().name(),clean(input.unit()),input.reorderLevel());
        audit.record(actor,"STOCK_ITEM_CREATED",(long)row.get("id"),"","",row);
        return row;
    }

    @GetMapping("/warehouses")
    public List<Map<String,Object>> warehouses(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("""
                SELECT w.id,w.name,w.plantation_id,p.name AS plantation FROM stock_warehouses w
                LEFT JOIN plantations p ON p.farm_id=w.farm_id AND p.id=w.plantation_id
                WHERE w.farm_id=? ORDER BY w.name,w.id
                """,actor.farm());
    }

    @PostMapping("/warehouses")
    @Transactional
    public Map<String,Object> warehouse(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Warehouse input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var row=db.one("INSERT INTO stock_warehouses(farm_id,name,plantation_id) VALUES (?,?,?) RETURNING id,name",
                actor.farm(),clean(input.name()),input.plantationId());
        audit.record(actor,"WAREHOUSE_CREATED",(long)row.get("id"),"","",row);
        return row;
    }

    @GetMapping("/balances")
    public List<Map<String,Object>> balances(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("""
                SELECT i.name AS item,w.name AS warehouse,i.unit,sum(m.quantity) AS quantity,sum(m.value) AS value
                FROM stock_moves m JOIN stock_items i ON i.farm_id=m.farm_id AND i.id=m.item_id
                JOIN stock_warehouses w ON w.farm_id=m.farm_id AND w.id=m.warehouse_id
                WHERE m.farm_id=? GROUP BY i.id,w.id ORDER BY i.name,w.name,i.id,w.id
                """,actor.farm());
    }

    @GetMapping("/operations")
    public List<Map<String,Object>> operations(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="0") int page,
                                               @RequestParam(defaultValue="50") int size) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("""
                SELECT s.id,s.posted_on,s.kind,s.description,s.batch,s.expires_on,s.journal_id,s.reverses_id,
                  string_agg(i.name||' '||m.quantity::text||' '||i.unit||' ('||w.name||')',', ' ORDER BY m.id) AS movements,
                  EXISTS(SELECT 1 FROM stock_operations r WHERE r.farm_id=s.farm_id AND r.reverses_id=s.id) AS reversed
                FROM stock_operations s JOIN stock_moves m ON m.farm_id=s.farm_id AND m.operation_id=s.id
                JOIN stock_items i ON i.farm_id=m.farm_id AND i.id=m.item_id JOIN stock_warehouses w ON w.farm_id=m.farm_id AND w.id=m.warehouse_id
                WHERE s.farm_id=? GROUP BY s.id ORDER BY s.posted_on DESC,s.id DESC LIMIT ? OFFSET ?
                """,actor.farm(),size,offset(page,size));
    }

    @PostMapping("/operations")
    @Transactional
    public Map<String,Object> record(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Operation input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        finance.lock(actor);
        var hash=fingerprint(input);
        var prior=replay(actor,input.requestKey(),hash);
        if (prior!=null) return prior;
        finance.validate(actor,input.date(),input.scope());
        if (input.expiresOn()!=null && input.expiresOn().isBefore(input.date())) throw DomainError.invalid("Expiry precedes the operation date.");
        if (input.dueDate()!=null && input.dueDate().isBefore(input.date())) throw DomainError.invalid("Due date precedes the operation date.");
        var item=position(actor,input.itemId(),input.warehouseId(),input.date(),null);
        long stock=finance.system(actor,"STOCK");
        var cost=input.amount()==null ? ZERO : input.amount().setScale(2);
        var quantity=input.quantity().setScale(3);
        var movements=new ArrayList<Movement>();
        var lines=new ArrayList<Finance.Line>();
        String postingKind=input.kind().name();
        if (input.credit() && input.kind()!=Kind.PURCHASE && input.kind()!=Kind.SALE)
            throw DomainError.invalid("Credit is available for purchases and sales.");
        if (input.contactId()!=null) db.one("SELECT id FROM business_contacts WHERE id=? AND farm_id=?",input.contactId(),actor.farm());
        switch(input.kind()) {
            case OPENING -> {
                movements.add(new Movement(input.itemId(),input.warehouseId(),quantity,cost));
                pair(lines,stock,finance.system(actor,"CAPITAL"),cost);
            }
            case PURCHASE -> {
                if (cost.signum()==0) throw DomainError.invalid("Enter the total purchase cost.");
                long source;
                if (input.credit()) { finance.party(actor,input.contactId(),"SUPPLIER"); source=finance.system(actor,"SUPPLIERS"); postingKind="CREDIT_PURCHASE"; }
                else source=finance.cash(actor,input.cashAccountId());
                movements.add(new Movement(input.itemId(),input.warehouseId(),quantity,cost));
                pair(lines,stock,source,cost);
            }
            case HARVEST -> {
                if (!"RAW".equals(item.get("kind"))) throw DomainError.invalid("Harvest output must be a raw produce item.");
                if (input.scope()==null || input.scope().plantationId()==null) throw DomainError.invalid("Select a plantation for the harvest.");
                movements.add(new Movement(input.itemId(),input.warehouseId(),quantity,cost));
                if (cost.signum()>0) pair(lines,stock,finance.cash(actor,input.cashAccountId()),cost);
            }
            case CONSUME,LOSS -> {
                BigDecimal value=issue(item,quantity);
                movements.add(new Movement(input.itemId(),input.warehouseId(),quantity.negate(),value.negate()));
                pair(lines,finance.system(actor,"OPERATIONS"),stock,value);
            }
            case TRANSFER -> {
                if (input.destinationId()==null || input.destinationId()==input.warehouseId()) throw DomainError.invalid("Choose a different destination warehouse.");
                position(actor,input.itemId(),input.destinationId(),input.date(),null);
                BigDecimal value=issue(item,quantity);
                movements.add(new Movement(input.itemId(),input.warehouseId(),quantity.negate(),value.negate()));
                movements.add(new Movement(input.itemId(),input.destinationId(),quantity,value));
            }
            case PROCESS -> {
                if (!"RAW".equals(item.get("kind")) || input.outputItemId()==null || input.outputQuantity()==null)
                    throw DomainError.invalid("Select raw produce and a finished item with its output quantity.");
                long destination=input.destinationId()==null ? input.warehouseId() : input.destinationId();
                var output=position(actor,input.outputItemId(),destination,input.date(),null);
                if (!"FINISHED".equals(output.get("kind"))) throw DomainError.invalid("Choose a finished produce item.");
                BigDecimal value=issue(item,quantity);
                movements.add(new Movement(input.itemId(),input.warehouseId(),quantity.negate(),value.negate()));
                movements.add(new Movement(input.outputItemId(),destination,input.outputQuantity(),value.add(cost)));
                if (cost.signum()>0) pair(lines,stock,finance.cash(actor,input.cashAccountId()),cost);
            }
            case SALE -> {
                if (!Set.of("RAW","FINISHED").contains(item.get("kind")) || cost.signum()==0)
                    throw DomainError.invalid("Choose produce and enter the total sale proceeds.");
                long source;
                if (input.credit()) { finance.party(actor,input.contactId(),"BUYER"); source=finance.system(actor,"BUYERS"); postingKind="CREDIT_SALE"; }
                else source=finance.cash(actor,input.cashAccountId());
                BigDecimal value=issue(item,quantity);
                movements.add(new Movement(input.itemId(),input.warehouseId(),quantity.negate(),value.negate()));
                pair(lines,source,finance.system(actor,"SALES"),cost);
                pair(lines,finance.system(actor,"COGS"),stock,value);
            }
        }
        String description=clean(input.description());
        if (description.isEmpty()) description=input.kind().name()+" · "+item.get("name");
        Long journal=lines.isEmpty()?null:finance.post(actor,new Finance.Posting(input.date(),postingKind,description,
                input.scope(),input.contactId(),null,null,input.dueDate(),input.reference(),
                input.paymentMethod()==null?null:input.paymentMethod().name()),lines,null,null,null);
        return store(actor,input.date(),input.kind().name(),description,input.reference(),input.batch(),input.expiresOn(),
                input.scope(),journal,null,input.requestKey(),hash,movements);
    }

    @PostMapping("/operations/{id}/reverse")
    @Transactional
    public Map<String,Object> reverse(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@Valid @RequestBody Reversal input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        finance.lock(actor);
        String hash=fingerprint(List.of(id,input));
        var prior=replay(actor,input.requestKey(),hash);
        if(prior!=null) return prior;
        var original=db.one("SELECT * FROM stock_operations WHERE farm_id=? AND id=?",actor.farm(),id);
        finance.validate(actor,input.date(),null);
        if (original.get("reverses_id")!=null || Boolean.TRUE.equals(db.sql.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM stock_operations WHERE farm_id=? AND reverses_id=?)",Boolean.class,actor.farm(),id)))
            throw DomainError.conflict("This stock operation cannot be reversed again.");
        if (input.date().isBefore((LocalDate)original.get("posted_on"))) throw DomainError.invalid("Reversal cannot precede the operation.");
        var movements=db.sql.query("""
                SELECT item_id,warehouse_id,-quantity,-value FROM stock_moves WHERE farm_id=? AND operation_id=? ORDER BY id
                """,(rs,n)->new Movement(rs.getLong(1),rs.getLong(2),rs.getBigDecimal(3),rs.getBigDecimal(4)),actor.farm(),id);
        for (var movement:movements)
            position(actor,movement.item(),movement.warehouse(),input.date(),id);
        Long journal=(Long)original.get("journal_id");
        if (journal!=null) {
            finance.checkSettlements(actor,journal);
            journal=finance.reversePosting(actor,finance.journal(actor,journal),input.date(),clean(input.reason()),null,null);
        }
        return store(actor,input.date(),"REVERSAL",clean(input.reason()),(String)original.get("reference"),(String)original.get("batch"),
                null,Finance.Scope.of(original),journal,id,input.requestKey(),hash,movements);
    }

    private Map<String,Object> position(Actor actor,long item,long warehouse,LocalDate date,Long expectedLatest) {
        db.one("SELECT id FROM stock_warehouses WHERE farm_id=? AND id=?",actor.farm(),warehouse);
        var row=db.one("""
                SELECT i.name,i.kind,coalesce(sum(m.quantity),0) AS quantity,coalesce(sum(m.value),0) AS value,
                    max(s.posted_on) AS last_date,max(s.id) FILTER(WHERE s.reverses_id IS NULL AND NOT EXISTS
                        (SELECT 1 FROM stock_operations r WHERE r.farm_id=s.farm_id AND r.reverses_id=s.id)) AS last_id
                FROM stock_items i LEFT JOIN stock_moves m ON m.farm_id=i.farm_id AND m.item_id=i.id AND m.warehouse_id=?
                LEFT JOIN stock_operations s ON s.id=m.operation_id AND s.farm_id=m.farm_id
                WHERE i.farm_id=? AND i.id=? GROUP BY i.id
                """,warehouse,actor.farm(),item);
        if (row.get("last_date") instanceof LocalDate latest && date.isBefore(latest))
            throw DomainError.conflict("This item already has a later movement at this warehouse.");
        if (expectedLatest!=null && !expectedLatest.equals(row.get("last_id")))
            throw DomainError.conflict("Reverse later movements for these stock positions first.");
        return row;
    }

    private BigDecimal issue(Map<String,Object> position,BigDecimal quantity) {
        var available=money(position.get("quantity"));
        if (quantity.compareTo(available)>0) throw DomainError.conflict("Insufficient stock at the selected warehouse.");
        var value=money(position.get("value"));
        if (quantity.compareTo(available)==0) return value;
        return value.multiply(quantity).divide(available,2,RoundingMode.HALF_UP);
    }

    private static void pair(List<Finance.Line> lines,long debit,long credit,BigDecimal cost) {
        if (cost.signum()>0) {
            lines.add(new Finance.Line(debit,cost));
            lines.add(new Finance.Line(credit,cost.negate()));
        }
    }

    private Map<String,Object> replay(Actor actor,UUID key,String hash) {
        var rows=db.rows("SELECT id,kind,posted_on,journal_id,request_hash FROM stock_operations WHERE farm_id=? AND request_key=?",actor.farm(),key);
        if (rows.isEmpty()) return null;
        var row=rows.getFirst();
        if (!hash.equals(row.remove("request_hash"))) throw DomainError.conflict("The operation key was already used with different details.");
        return row;
    }

    private Map<String,Object> store(Actor actor,LocalDate date,String kind,String description,String reference,String batch,LocalDate expires,
                                     Finance.Scope scope,Long journal,Long reverses,UUID key,String hash,List<Movement> movements) {
        var row=db.one("""
                INSERT INTO stock_operations(farm_id,posted_on,kind,description,reference,batch,expires_on,plantation_id,
                    block_id,journal_id,reverses_id,recorded_by,request_key,request_hash)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id,kind,posted_on,journal_id
                """,actor.farm(),date,kind,description,clean(reference),clean(batch),expires,scope==null?null:scope.plantationId(),
                scope==null?null:scope.blockId(),journal,reverses,actor.id(),key,hash);
        long id=(long)row.get("id");
        db.sql.batchUpdate("INSERT INTO stock_moves(farm_id,operation_id,item_id,warehouse_id,quantity,value) VALUES (?,?,?,?,?,?)",
                movements.stream().map(m->new Object[]{actor.farm(),id,m.item(),m.warehouse(),m.quantity(),m.value()}).toList());
        audit.record(actor,"STOCK_OPERATION",id,kind,"",row);
        return row;
    }
}
