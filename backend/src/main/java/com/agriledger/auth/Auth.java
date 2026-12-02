package com.agriledger.auth;

import com.agriledger.audit.Audit;
import com.agriledger.common.DomainError;
import com.agriledger.security.Actor;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.SecretKey;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class Auth {
    private final JdbcTemplate db;
    private final Audit audit;
    private final BCryptPasswordEncoder passwords;
    private final SecretKey jwtKey;
    private final String dummy;
    private final Map<String, Limit> limits = new ConcurrentHashMap<>();

    public Auth(JdbcTemplate db, Audit audit, BCryptPasswordEncoder passwords, SecretKey jwtKey) {
        this.db = db;
        this.audit = audit;
        this.passwords = passwords;
        this.jwtKey = jwtKey;
        this.dummy = passwords.encode(UUID.randomUUID().toString());
    }

    public record Credentials(@NotBlank @Size(max=80) String username, @NotBlank @Size(max=72) String password) {}
    public record Login(String accessToken, String username, String role, Instant expiresAt, long userId, long farmId) {}
    public record PasswordReset(@NotBlank @Size(min=12,max=72) String password) {}
    private record Limit(Instant end, int attempts) {}

    @PostMapping("/login")
    @SecurityRequirements
    @Transactional(noRollbackFor = DomainError.class)
    public ResponseEntity<Login> login(@Valid @RequestBody Credentials input, HttpServletRequest request) {
        Instant now = Instant.now();
        throttle(request.getRemoteAddr(), now);
        var rows = db.queryForList("""
                SELECT id,farm_id,password_hash,role,failures,blocked_until FROM users WHERE username=? FOR UPDATE
                """, input.username().strip().toLowerCase(Locale.ROOT));
        var user = rows.isEmpty() ? null : rows.getFirst();
        boolean matches = input.password().getBytes(StandardCharsets.UTF_8).length <= 72
                && passwords.matches(input.password(), user == null ? dummy : (String) user.get("password_hash"));
        if (user == null) throw new DomainError(HttpStatus.UNAUTHORIZED, "Invalid username or password.");
        var actor = new Actor((long) user.get("id"), (long) user.get("farm_id"), (String) user.get("role"));
        var blockedUntil = (java.sql.Timestamp) user.get("blocked_until");
        if (blockedUntil != null && blockedUntil.toInstant().isAfter(now))
            throw new DomainError(HttpStatus.TOO_MANY_REQUESTS, "Try again in 15 minutes.");
        if (!matches) {
            int failures = blockedUntil == null ? (int) user.get("failures") + 1 : 1;
            db.update("UPDATE users SET failures=?,blocked_until=? WHERE id=?", failures,
                    failures >= 5 ? java.sql.Timestamp.from(now.plusSeconds(900)) : null, actor.id());
            audit.record(actor,"LOGIN_FAILED",actor.id(),"","","");
            throw new DomainError(HttpStatus.UNAUTHORIZED, "Invalid username or password.");
        }
        db.update("UPDATE users SET failures=0,blocked_until=NULL WHERE id=?", actor.id());
        db.update("DELETE FROM access_sessions WHERE expires_at <= now()");
        UUID id = UUID.randomUUID();
        Instant expires = now.plusSeconds(3600);
        db.update("INSERT INTO access_sessions VALUES (?,?,?)", id, actor.id(), java.sql.Timestamp.from(expires));
        audit.record(actor,"LOGIN",actor.id(),"","","");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Login(sign(actor,id,now,expires), input.username().strip(), actor.role(), expires, actor.id(), actor.farm()));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void logout(@AuthenticationPrincipal Jwt jwt) {
        var actor = Actor.from(jwt);
        db.update("DELETE FROM access_sessions WHERE id=? AND user_id=?", UUID.fromString(jwt.getId()), actor.id());
        audit.record(actor,"LOGOUT",actor.id(),"","","");
    }

    @PutMapping("/users/{id}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void reset(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody PasswordReset input) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        validatePassword(input.password());
        int changed = db.update("UPDATE users SET password_hash=?,failures=0,blocked_until=NULL WHERE id=? AND farm_id=?",
                passwords.encode(input.password()), id, actor.farm());
        if (changed == 0) throw DomainError.missing("User not found.");
        db.update("DELETE FROM access_sessions WHERE user_id=?", id);
        audit.record(actor,"PASSWORD_RESET",id,"","","");
    }

    @GetMapping("/users")
    public List<Map<String,Object>> accounts(@AuthenticationPrincipal Jwt jwt) {
        var actor = Actor.from(jwt);
        actor.requireOwner();
        return db.queryForList("SELECT id,username,role FROM users WHERE farm_id=? ORDER BY id", actor.farm());
    }

    private synchronized void throttle(String ip, Instant now) {
        limits.values().removeIf(limit -> !limit.end().isAfter(now));
        var limit = limits.get(ip);
        if (limit == null && limits.size() >= 10000 || limit != null && limit.attempts() >= 40)
            throw new DomainError(HttpStatus.TOO_MANY_REQUESTS, "Too many login attempts. Try again in 15 minutes.");
        limits.put(ip, limit == null ? new Limit(now.plusSeconds(900), 1) : new Limit(limit.end(), limit.attempts() + 1));
    }

    private String sign(Actor actor, UUID id, Instant now, Instant expires) {
        try {
            var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder()
                    .issuer("agriledger").subject(Long.toString(actor.id())).jwtID(id.toString())
                    .issueTime(Date.from(now)).expirationTime(Date.from(expires))
                    .claim("farm",actor.farm()).claim("role",actor.role()).build());
            jwt.sign(new MACSigner(jwtKey));
            return jwt.serialize();
        } catch (JOSEException error) {
            throw new IllegalStateException("Could not sign access token.", error);
        }
    }

    private static void validatePassword(String password) {
        if (password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw DomainError.invalid("Use at least 12 characters and at most 72 UTF-8 bytes.");
    }

    @Bean
    ApplicationRunner bootstrap(@Value("${app.farm-name}") String name, @Value("${app.owner-password}") String owner,
                                @Value("${app.supervisor-password}") String supervisor,
                                org.springframework.transaction.support.TransactionTemplate tx) {
        return args -> tx.executeWithoutResult(status -> {
            db.update("INSERT INTO farms(id,name) VALUES (1,?) ON CONFLICT DO NOTHING", name);
            bootstrapUser("owner","OWNER",owner);
            bootstrapUser("supervisor","SUPERVISOR",supervisor);
            if (!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM users WHERE role='OWNER')", Boolean.class)))
                throw new IllegalStateException("Set OWNER_PASSWORD to create the initial owner account.");
        });
    }

    private void bootstrapUser(String username, String role, String password) {
        if (password.isEmpty() || Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM users WHERE username=?)", Boolean.class, username))) return;
        validatePassword(password);
        db.update("INSERT INTO users(farm_id,username,password_hash,role) VALUES (1,?,?,?) ON CONFLICT DO NOTHING",
                username, passwords.encode(password), role);
    }
}
