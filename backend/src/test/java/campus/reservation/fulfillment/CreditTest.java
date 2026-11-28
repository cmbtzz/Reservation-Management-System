package campus.reservation.fulfillment;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CreditTest {
    @Test void rollingSuspensionAndRevocation() {
        var third=LocalDateTime.of(2026,11,14,9,15);
        var events=List.of(third.minusDays(12),third.minusDays(6),third);
        assertFalse(Credit.eligible(events,third.plusDays(7).minusSeconds(1)));
        assertTrue(Credit.eligible(events,third.plusDays(7)));
        assertTrue(Credit.eligible(events.subList(1,3),third.plusDays(1)));
        assertFalse(Credit.eligible(List.of(events.get(0),events.get(1),third,third.plusDays(1)),third.plusDays(7)));
    }
}
