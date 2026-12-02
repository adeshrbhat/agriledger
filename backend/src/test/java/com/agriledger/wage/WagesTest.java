package com.agriledger.wage;

import static org.assertj.core.api.Assertions.*;
import com.agriledger.common.DomainError;
import java.math.BigDecimal;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class WagesTest {
    @Test
    void fractionalHoursAndBreaksRoundOnce() {
        int minutes = Wages.paidMinutes(LocalTime.of(8, 0), LocalTime.of(9, 5), 20);
        assertThat(minutes).isEqualTo(45);
        assertThat(Wages.earned(minutes, new BigDecimal("73.75"))).isEqualByComparingTo("55.31");
        assertThat(Wages.earned(15, new BigDecimal("10.02"))).isEqualByComparingTo("2.51");
    }

    @Test
    void deniesInvalidTimesAndBreaks() {
        var start = LocalTime.of(9,0);
        assertThatThrownBy(() -> Wages.paidMinutes(start,start,0)).isInstanceOf(DomainError.class);
        assertThatThrownBy(() -> Wages.paidMinutes(start,start.plusHours(1),61)).isInstanceOf(DomainError.class);
        assertThatThrownBy(() -> Wages.paidMinutes(start,start.plusHours(1),-1)).isInstanceOf(DomainError.class);
        assertThatThrownBy(() -> Wages.paidMinutes(start,start.plusSeconds(61),0)).isInstanceOf(DomainError.class);
    }
}
