package com.agriledger.analytics;

import com.agriledger.common.*;
import com.agriledger.farm.FarmClock;
import com.agriledger.report.Reports;
import com.agriledger.security.Actor;
import java.net.http.HttpClient;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.*;

@RestController
@RequestMapping("/api/v1/analytics")
public class AnalyticsApi {
    private final Reports reports;
    private final FarmClock clock;
    private final Database db;
    private final RestClient client;

    public AnalyticsApi(Reports reports,FarmClock clock,Database db,@Value("${app.analytics-url}") String url,
                        @Value("${app.analytics-key}") String key) {
        if (key.length()<24) throw new IllegalArgumentException("ANALYTICS_KEY must have at least 24 characters.");
        this.reports=reports;
        this.clock=clock;
        this.db=db;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client=RestClient.builder().baseUrl(url).requestFactory(factory).defaultHeader("X-Analytics-Key",key).build();
    }

    @GetMapping({"/summary","/expense-trends","/anomalies"})
    public Object summary(@AuthenticationPrincipal Jwt jwt,@RequestParam(required=false) LocalDate from,
                          @RequestParam(required=false) LocalDate to) {
        var actor=Actor.from(jwt);
        actor.requireOwner();
        var today=clock.now(actor.farm()).toLocalDate();
        from=from==null ? today.minusDays(29) : from;
        to=to==null ? today : to;
        if (from.isAfter(to) || from.plusDays(366).isBefore(to)) throw DomainError.invalid("Choose at most 367 days.");
        var payments=db.rows("""
                SELECT id,employee_id,payment_date AS date,amount,method FROM payments p
                WHERE farm_id=? AND payment_date BETWEEN ? AND ?
                    AND NOT EXISTS(SELECT 1 FROM ledger_entries l WHERE l.payment_id=p.id AND l.kind='REVERSAL')
                ORDER BY id LIMIT 5001
                """,actor.farm(),from,to);
        if (payments.size()>5000) throw DomainError.invalid("Narrow the analytics date range.");
        var workers=db.rows("""
                SELECT e.id AS employee_id,coalesce(sum(l.amount),0) AS balance,
                  coalesce(sum(l.amount) FILTER (WHERE l.kind IN ('WAGE','CORRECTION') AND l.entry_date BETWEEN ? AND ?),0) AS earned
                FROM employees e LEFT JOIN ledger_entries l ON l.farm_id=e.farm_id AND l.employee_id=e.id
                WHERE e.farm_id=? GROUP BY e.id ORDER BY e.id LIMIT 5001
                """,from,to,actor.farm());
        if (workers.size()>5000) throw DomainError.invalid("Analytics supports up to 5,000 workers per farm.");
        try {
            return client.post().uri("/analytics/summary").body(Map.of(
                    "attendance",reports.attendanceTrend(actor,from,to),
                    "expenses",reports.expenseTrend(actor,from,to),"payments",payments,
                    "workers",workers,"task_costs",reports.taskExpenses(actor,from,to)))
                    .retrieve().body(Map.class);
        } catch (RestClientException error) {
            throw new DomainError(HttpStatus.SERVICE_UNAVAILABLE,"Analytics is unavailable. Attendance and ledger operations remain available.");
        }
    }
}
