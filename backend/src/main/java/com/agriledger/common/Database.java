package com.agriledger.common;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class Database {
    private static final ColumnMapRowMapper ROWS = new ColumnMapRowMapper() {
        @Override
        protected Object getColumnValue(ResultSet rs, int index) throws SQLException {
            Object value = super.getColumnValue(rs,index);
            return switch (value) {
                case java.sql.Date date -> date.toLocalDate();
                case java.sql.Time time -> time.toLocalTime();
                case java.sql.Timestamp timestamp -> timestamp.toInstant();
                case null -> null;
                default -> value;
            };
        }
    };
    public final JdbcTemplate sql;
    private final NamedParameterJdbcTemplate named;
    public Database(JdbcTemplate sql) { this.sql = sql; this.named = new NamedParameterJdbcTemplate(sql); }

    public Map<String,Object> one(String query, Object... args) {
        return rows(query,args).stream().findFirst()
                .orElseThrow(() -> DomainError.missing("Record not found."));
    }

    public List<Map<String,Object>> rows(String query, Object... args) {
        return sql.query(query,ROWS,args);
    }

    public List<Map<String,Object>> namedRows(String query,Map<String,?> args) {
        return named.query(query,args,ROWS);
    }

    public static String clean(String text) { return text == null ? "" : text.strip(); }

    public static BigDecimal money(Object value) { return (BigDecimal) value; }

    public static int offset(int page, int size) {
        if (size < 1 || size > 100 || page < 0 || page > 100000)
            throw DomainError.invalid("Use a nonnegative page and a size between 1 and 100.");
        return page * size;
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = new tools.jackson.databind.json.JsonMapper();

    public static String fingerprint(Object request) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(JSON.writeValueAsBytes(request)));
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
