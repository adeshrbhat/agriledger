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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/business")
public class Operations {
    private final Finance finance;
    private final Database db;
    private final FarmClock clock;
    private final Audit audit;
    public Operations(Finance finance,Database db,FarmClock clock,Audit audit){this.finance=finance;this.db=db;this.clock=clock;this.audit=audit;}

    record Asset(@NotBlank @Size(max=120) String name,@NotBlank @Size(max=80) String category,@Size(max=100) String serialNumber,
                 @Positive Long plantationId,@NotNull LocalDate date,@NotNull @PositiveOrZero @Digits(integer=14,fraction=2) BigDecimal cost,
                 @Min(1) @Max(1200) Integer lifespanMonths,@Size(max=60) String condition,
                 @Positive Long assetAccountId,@Positive Long cashAccountId,@NotNull UUID requestKey){}
    record Service(@NotNull LocalDate date,LocalDate nextService,@NotBlank @Size(max=500) String description,
                   @NotNull @PositiveOrZero @Digits(integer=14,fraction=2) BigDecimal cost,@Positive Long cashAccountId,@NotNull UUID requestKey){}
    enum ObservationKind { ACTIVITY,IRRIGATION,RAINFALL,CROP_HEALTH,MARKET_PRICE }
    record Observation(@NotNull ObservationKind kind,@NotNull LocalDate date,@NotBlank @Size(max=120) String title,
                       @PositiveOrZero @Digits(integer=12,fraction=3) BigDecimal measured,@Size(max=40) String unit,
                       @Size(max=160) String source,@Size(max=500) String notes,@Valid Finance.Scope scope) {}

    @GetMapping("/assets")
    public List<Map<String,Object>> assets(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt);actor.requireOwner();
        return db.rows("""
                SELECT a.id,a.name,a.category,a.serial_number,a.acquired_on,a.cost,p.name AS plantation,a.condition,
                    a.lifespan_months,svc.next_service,CASE WHEN a.lifespan_months IS NOT NULL THEN
                    round(a.cost*greatest(0,1-((?::date-a.acquired_on)/30.4375)/a.lifespan_months),2) END AS estimated_book_value
                FROM plantation_assets a LEFT JOIN plantations p ON p.farm_id=a.farm_id AND p.id=a.plantation_id
                LEFT JOIN LATERAL (SELECT next_service FROM asset_services s WHERE s.farm_id=a.farm_id AND s.asset_id=a.id
                    ORDER BY s.serviced_on DESC,s.id DESC LIMIT 1) svc ON true
                WHERE a.farm_id=? ORDER BY a.name,a.id
                """,clock.now(actor.farm()).toLocalDate(),actor.farm());
    }

    @PostMapping("/assets")
    @Transactional
    public Map<String,Object> asset(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Asset input) {
        var actor=Actor.from(jwt);actor.requireOwner();finance.lock(actor);
        var hash=fingerprint(input);
        var prior=replay(actor,"plantation_assets",input.requestKey(),hash);
        if(prior!=null) return prior;
        var scope=new Finance.Scope(input.plantationId(),null);
        finance.validate(actor,input.date(),scope);
        Long journal=null;
        if(input.cost().signum()>0) {
            long debit=finance.account(actor,input.assetAccountId(),"ASSET");
            long credit=input.cashAccountId()==null?finance.system(actor,"CAPITAL"):finance.cash(actor,input.cashAccountId());
            journal=finance.post(actor,new Finance.Posting(input.date(),"ASSET_PURCHASE",clean(input.name()),scope,
                    null,null,null,null,clean(input.serialNumber()),null),
                    List.of(new Finance.Line(debit,input.cost()),new Finance.Line(credit,input.cost().negate())),null,null,null);
        }
        var row=db.one("""
                INSERT INTO plantation_assets(farm_id,name,category,serial_number,plantation_id,acquired_on,cost,lifespan_months,
                   condition,journal_id,request_key,request_hash) VALUES (?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id,name,journal_id
                """,actor.farm(),clean(input.name()),clean(input.category()),clean(input.serialNumber()),input.plantationId(),
                input.date(),input.cost(),input.lifespanMonths(),clean(input.condition()),journal,input.requestKey(),hash);
        audit.record(actor,"ASSET_REGISTERED",(long)row.get("id"),"","",row);
        return row;
    }

    @GetMapping("/assets/services")
    public List<Map<String,Object>> services(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="0") int page) {
        var actor=Actor.from(jwt);actor.requireOwner();
        return db.rows("""
                SELECT s.id,a.name AS asset,s.serviced_on,s.description,s.cost,s.next_service,s.journal_id
                FROM asset_services s JOIN plantation_assets a ON a.farm_id=s.farm_id AND a.id=s.asset_id
                WHERE s.farm_id=? ORDER BY s.serviced_on DESC,s.id DESC LIMIT 50 OFFSET ?
                """,actor.farm(),offset(page,50));
    }

    @PostMapping("/assets/{asset}/services")
    @Transactional
    public Map<String,Object> service(@AuthenticationPrincipal Jwt jwt,@PathVariable long asset,@Valid @RequestBody Service input) {
        var actor=Actor.from(jwt);actor.requireOwner();finance.lock(actor);
        var hash=fingerprint(List.of(asset,input));
        var prior=replay(actor,"asset_services",input.requestKey(),hash);
        if(prior!=null) return prior;
        var origin=db.one("SELECT name,plantation_id,acquired_on FROM plantation_assets WHERE farm_id=? AND id=?",actor.farm(),asset);
        var scope=Finance.Scope.of(origin);
        finance.validate(actor,input.date(),scope);
        if(input.date().isBefore((LocalDate)origin.get("acquired_on"))||input.nextService()!=null&&input.nextService().isBefore(input.date()))
            throw DomainError.invalid("Choose a service date after acquisition and a later next service date.");
        Long journal=null;
        if(input.cost().signum()>0)
            journal=finance.post(actor,new Finance.Posting(input.date(),"ASSET_SERVICE",clean(input.description()),scope,
                    null,null,null,null,"",null), List.of(new Finance.Line(finance.system(actor,"OPERATIONS"),input.cost()),
                    new Finance.Line(finance.cash(actor,input.cashAccountId()),input.cost().negate())),null,null,null);
        var row=db.one("""
                INSERT INTO asset_services(farm_id,asset_id,serviced_on,next_service,description,cost,journal_id,request_key,request_hash)
                VALUES (?,?,?,?,?,?,?,?,?) RETURNING id,journal_id
                """,actor.farm(),asset,input.date(),input.nextService(),clean(input.description()),input.cost(),journal,input.requestKey(),hash);
        audit.record(actor,"ASSET_SERVICED",(long)row.get("id"),"","",row);
        return row;
    }

    @GetMapping("/observations")
    public List<Map<String,Object>> observations(@AuthenticationPrincipal Jwt jwt,@RequestParam(required=false) ObservationKind kind,
                                                  @RequestParam(defaultValue="0") int page) {
        var actor=Actor.from(jwt);actor.requireOwner();
        String name=kind==null?null:kind.name();
        return db.rows("""
                SELECT o.id,o.kind,o.title,o.observed_on,p.name AS plantation,b.name AS block,o.measured,o.unit,o.source,o.notes
                FROM farm_observations o LEFT JOIN plantations p ON p.farm_id=o.farm_id AND p.id=o.plantation_id
                LEFT JOIN plantation_blocks b ON b.farm_id=o.farm_id AND b.plantation_id=o.plantation_id AND b.id=o.block_id
                WHERE o.farm_id=? AND (cast(? AS text) IS NULL OR o.kind=?)
                ORDER BY o.observed_on DESC,o.id DESC LIMIT 50 OFFSET ?
                """,actor.farm(),name,name,offset(page,50));
    }

    @PostMapping("/observations")
    @Transactional
    public Map<String,Object> observe(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Observation input) {
        var actor=Actor.from(jwt);actor.requireOwner();
        var scope=input.scope();
        finance.validate(actor,input.date(),scope);
        if(Set.of(ObservationKind.RAINFALL,ObservationKind.MARKET_PRICE).contains(input.kind()) &&
                (input.measured()==null||clean(input.unit()).isEmpty()||clean(input.source()).isEmpty()))
            throw DomainError.invalid("Enter a measured value, unit and source.");
        var row=db.one("""
                INSERT INTO farm_observations(farm_id,kind,title,observed_on,plantation_id,block_id,measured,unit,source,notes,recorded_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?) RETURNING id,title,observed_on
                """,actor.farm(),input.kind().name(),clean(input.title()),input.date(),scope==null?null:scope.plantationId(),
                scope==null?null:scope.blockId(),input.measured(),clean(input.unit()),clean(input.source()),clean(input.notes()),actor.id());
        audit.record(actor,"FARM_OBSERVATION",(long)row.get("id"),input.kind().name(),"",row);
        return row;
    }

    private Map<String,Object> replay(Actor actor,String table,UUID key,String hash) {
        var rows=db.rows("SELECT id,journal_id,request_hash FROM "+table+" WHERE farm_id=? AND request_key=?",actor.farm(),key);
        if(rows.isEmpty())return null;
        var row=rows.getFirst();
        if(!hash.equals(row.remove("request_hash")))throw DomainError.conflict("The operation key was reused.");
        return row;
    }
}
