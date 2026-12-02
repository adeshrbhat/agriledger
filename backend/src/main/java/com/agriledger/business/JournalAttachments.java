package com.agriledger.business;

import com.agriledger.audit.Audit;
import com.agriledger.common.*;
import com.agriledger.security.Actor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/business/transactions/{journal}/attachments")
public class JournalAttachments {
    private final Database db;
    private final Audit audit;

    public JournalAttachments(Database db,Audit audit){this.db=db;this.audit=audit;}

    @GetMapping
    public List<Map<String,Object>> list(@AuthenticationPrincipal Jwt jwt,@PathVariable long journal) {
        var actor=Actor.from(jwt);actor.requireOwner();
        return db.rows("""
                SELECT id,filename,content_type,octet_length(content) AS size,created_at
                FROM journal_attachments WHERE farm_id=? AND journal_id=? ORDER BY id
                """,actor.farm(),journal);
    }

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public Map<String,Object> upload(@AuthenticationPrincipal Jwt jwt,@PathVariable long journal,@RequestPart MultipartFile file) throws IOException {
        var actor=Actor.from(jwt);actor.requireOwner();
        if(file.getSize()<8||file.getSize()>5_242_880) throw DomainError.invalid("Choose a file up to 5 MB.");
        db.one("SELECT id FROM business_journals WHERE farm_id=? AND id=? FOR UPDATE",actor.farm(),journal);
        int existing=db.sql.queryForObject("SELECT count(*) FROM journal_attachments WHERE farm_id=? AND journal_id=?",
                Integer.class,actor.farm(),journal);
        if(existing>=10)throw DomainError.conflict("This journal already has ten documents.");
        byte[] content=file.getBytes();
        var mime=signature(content);
        String provided=Database.clean(file.getOriginalFilename());
        String name=provided.replaceAll("[^\\p{L}\\p{N} ._()-]", "_").replaceFirst("^\\.+","").strip();
        if(name.isEmpty())name="Receipt";
        int suffix=name.lastIndexOf('.');
        if(suffix>0) name=name.substring(0,suffix);
        if(name.length()>140) name=name.substring(0,140);
        name+=switch(mime){case "application/pdf"->".pdf";case "image/jpeg"->".jpg";default->".png";};
        var row=db.one("""
                INSERT INTO journal_attachments(farm_id,journal_id,filename,content_type,content,uploaded_by)
                VALUES (?,?,?,?,?,?) RETURNING id,filename,content_type
                """,actor.farm(),journal,name,mime,content,actor.id());
        audit.record(actor,"JOURNAL_ATTACHMENT_ADDED",journal,"","",row);
        return row;
    }

    @GetMapping("/{id}")
    public ResponseEntity<byte[]> asset(@AuthenticationPrincipal Jwt jwt,@PathVariable long journal,@PathVariable long id){
        var actor=Actor.from(jwt);actor.requireOwner();
        var row=db.one("SELECT filename,content FROM journal_attachments WHERE farm_id=? AND journal_id=? AND id=?",actor.farm(),journal,id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("X-Content-Type-Options","nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename((String)row.get("filename"),StandardCharsets.UTF_8).build().toString())
                .body((byte[])row.get("content"));
    }

    private static String signature(byte[] bytes){
        if(Arrays.equals(bytes,0,5,"%PDF-".getBytes(StandardCharsets.US_ASCII),0,5))return "application/pdf";
        if((bytes[0]&255)==255&&(bytes[1]&255)==216&&(bytes[2]&255)==255)return "image/jpeg";
        byte[] png={(byte)137,80,78,71,13,10,26,10};
        if(Arrays.equals(bytes,0,8,png,0,8))return "image/png";
        throw DomainError.invalid("Use a PDF, JPEG or PNG document.");
    }
}
