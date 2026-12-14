package campus.reservation.fulfillment;

import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class StatisticsTest {
    @Test void sampleTwoSeats() {
        LocalDate date=LocalDate.of(2026,11,28);
        var start=date.atTime(14,0); var end=start.plusHours(1); var cutoff=start.plusMinutes(15);
        var open=new Statistics.Open(date.getDayOfWeek().getValue(),start.toLocalTime(),end.toLocalTime(),date,null,date.atStartOfDay(),null);
        var report=Statistics.aggregate(date.atStartOfDay(),date.plusDays(1).atStartOfDay(),end,
            List.of(new Statistics.Use(start,end,end,cutoff,start),new Statistics.Use(start,end,cutoff,cutoff,null)),List.of(open,open));
        assertEquals(.625,report.reservationRate()); assertEquals(.5,report.checkInRate());
        assertEquals(List.of(new Statistics.Slot("14:00",60)),report.popularSlots());
        assertTrue(report.csv().contains("reservationRate,0.625"));
    }
    @Test void crossMidnightClippedAndAssignedByStartDay() {
        var start=LocalDateTime.of(2026,11,28,23,30); var midnight=start.plusMinutes(30);
        var use=new Statistics.Use(start,start.plusHours(1),null,start.plusMinutes(15),start);
        var report=Statistics.aggregate(midnight,midnight.plusDays(1),midnight.plusHours(1),List.of(use),List.of());
        assertNull(report.checkInRate()); assertNull(report.reservationRate());
        assertEquals(List.of(new Statistics.Slot("00:00",30)),report.popularSlots());
    }
}
