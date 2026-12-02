package com.agriledger.business;

import static com.agriledger.common.Database.*;
import com.agriledger.audit.Audit;
import com.agriledger.common.*;
import com.agriledger.security.Actor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/business")
public class Plantations {
    private final Database db;
    private final Audit audit;

    public Plantations(Database db,Audit audit) { this.db=db; this.audit=audit; }
    enum Unit { ACRE,GUNTA,HECTARE,SQ_FT }
    enum ContactKind { SUPPLIER,BUYER,BOTH }
    record Plantation(@NotBlank @Size(max=120) String name,@Size(max=220) String location,@Size(max=80) String surveyNumber,
                      @NotNull @Positive @Digits(integer=12,fraction=3) BigDecimal area,@NotNull Unit unit,@Size(max=500) String notes) {}
    record Block(@Positive long plantationId,@NotBlank @Size(max=120) String name,@NotBlank @Size(max=100) String crop,
                 @NotNull @Positive @Digits(integer=12,fraction=3) BigDecimal area,
                 @PositiveOrZero int trees,@PositiveOrZero int productiveTrees) {}
    record Contact(@NotBlank @Size(max=120) String name,@NotNull ContactKind kind,@Size(max=24) String phone,@Size(max=500) String notes) {}
    record Status(@NotNull Boolean active) {}

    @GetMapping("/plantations")
    public List<Map<String,Object>> plantations(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("SELECT id,name,location,survey_number,area,unit,notes,active FROM plantations WHERE farm_id=? ORDER BY name,id",actor.farm());
    }

    @GetMapping("/blocks")
    public List<Map<String,Object>> blocks(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("""
                SELECT b.id,b.plantation_id,p.name AS plantation,b.name,b.crop,b.area,p.unit,b.trees,b.productive_trees
                FROM plantation_blocks b JOIN plantations p ON p.farm_id=b.farm_id AND p.id=b.plantation_id
                WHERE b.farm_id=? ORDER BY p.name,b.name,b.id
                """,actor.farm());
    }

    @PostMapping("/plantations")
    @Transactional
    public Map<String,Object> create(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Plantation input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var row=db.one("""
                INSERT INTO plantations(farm_id,name,location,survey_number,area,unit,notes) VALUES (?,?,?,?,?,?,?)
                RETURNING id,name,area,unit,location,survey_number,notes
                """,actor.farm(),clean(input.name()),clean(input.location()),clean(input.surveyNumber()),input.area(),input.unit().name(),clean(input.notes()));
        audit.record(actor,"PLANTATION_CREATED",(long)row.get("id"),"","",row);
        return row;
    }

    @PutMapping("/plantations/{id}")
    @Transactional
    public Map<String,Object> update(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@Valid @RequestBody Plantation input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var before=db.one("SELECT * FROM plantations WHERE farm_id=? AND id=? FOR UPDATE",actor.farm(),id);
        var row=db.one("""
                UPDATE plantations SET name=?,location=?,survey_number=?,area=?,unit=?,notes=?
                WHERE farm_id=? AND id=? RETURNING id,name,area,unit,location,survey_number,notes
                """,clean(input.name()),clean(input.location()),clean(input.surveyNumber()),input.area(),input.unit().name(),clean(input.notes()),actor.farm(),id);
        audit.record(actor,"PLANTATION_UPDATED",id,"",before,row);
        return row;
    }

    @PatchMapping("/plantations/{id}/status")
    @Transactional
    public Map<String,Object> status(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@Valid @RequestBody Status input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var before=db.one("SELECT active FROM plantations WHERE farm_id=? AND id=? FOR UPDATE",actor.farm(),id);
        var row=db.one("UPDATE plantations SET active=? WHERE farm_id=? AND id=? RETURNING id,active",input.active(),actor.farm(),id);
        audit.record(actor,"PLANTATION_STATUS",id,"",before,row);
        return row;
    }

    @PostMapping("/blocks")
    @Transactional
    public Map<String,Object> createBlock(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Block input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var farm=db.one("SELECT active FROM plantations WHERE farm_id=? AND id=?",actor.farm(),input.plantationId());
        if (!Boolean.TRUE.equals(farm.get("active")) || input.productiveTrees()>input.trees())
            throw DomainError.invalid("Choose an active plantation and a valid tree count.");
        var row=db.one("""
                INSERT INTO plantation_blocks(farm_id,plantation_id,name,crop,area,trees,productive_trees)
                VALUES (?,?,?,?,?,?,?) RETURNING id,name,crop,area
                """,actor.farm(),input.plantationId(),clean(input.name()),clean(input.crop()),input.area(),input.trees(),input.productiveTrees());
        audit.record(actor,"PLANTATION_BLOCK_CREATED",(long)row.get("id"),"","",row);
        return row;
    }

    @GetMapping("/contacts")
    public List<Map<String,Object>> contacts(@AuthenticationPrincipal Jwt jwt) {
        var actor=Actor.from(jwt); actor.requireOwner();
        return db.rows("SELECT id,name,kind,phone,notes FROM business_contacts WHERE farm_id=? ORDER BY name,id",actor.farm());
    }

    @PostMapping("/contacts")
    @Transactional
    public Map<String,Object> createContact(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Contact input) {
        var actor=Actor.from(jwt); actor.requireOwner();
        var row=db.one("""
                INSERT INTO business_contacts(farm_id,name,kind,phone,notes) VALUES (?,?,?,?,?) RETURNING id,name,kind
                """,actor.farm(),clean(input.name()),input.kind().name(),clean(input.phone()),clean(input.notes()));
        audit.record(actor,"BUSINESS_CONTACT_CREATED",(long)row.get("id"),"","",row);
        return row;
    }
}
