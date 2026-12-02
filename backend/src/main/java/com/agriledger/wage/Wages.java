package com.agriledger.wage;

import com.agriledger.common.DomainError;
import java.math.*;
import java.time.*;
import java.time.temporal.ChronoUnit;

public final class Wages {
    private Wages() {}

    public static int paidMinutes(LocalTime start, LocalTime end, int unpaidBreak) {
        if (start.getSecond() != 0 || end.getSecond() != 0 || start.getNano() != 0 || end.getNano() != 0)
            throw DomainError.invalid("Use whole-minute times.");
        long paid = ChronoUnit.MINUTES.between(start,end) - unpaidBreak;
        if (unpaidBreak < 0 || paid <= 0)
            throw DomainError.invalid("End time must follow start time and the break must leave paid minutes.");
        return Math.toIntExact(paid);
    }

    public static BigDecimal earned(int minutes, BigDecimal rate) {
        if (minutes <= 0 || rate.signum() < 0) throw DomainError.invalid("Invalid minutes or hourly rate.");
        return rate.multiply(BigDecimal.valueOf(minutes)).divide(BigDecimal.valueOf(60),2,RoundingMode.HALF_UP);
    }
}
