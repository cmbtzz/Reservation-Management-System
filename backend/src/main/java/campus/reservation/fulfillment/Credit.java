package campus.reservation.fulfillment;

import campus.reservation.contract.EligibilityPort;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class Credit implements EligibilityPort {
    private final BookingAccess access;
    Credit(BookingAccess access) { this.access=access; }
    public boolean canReserve(long userId) {
        var now=access.now();
        var events=access.db.query("""
            select v.occurred_at from violation v join reservation r on r.id=v.reservation_id
            where r.user_id=? and v.status='CONFIRMED' and v.occurred_at>? and v.occurred_at<=?
            order by v.occurred_at,v.id for share
            """,(rs,i)->rs.getTimestamp(1).toLocalDateTime(),userId,now.minusDays(37),now);
        return eligible(events,now);
    }
    static boolean eligible(List<LocalDateTime> events,LocalDateTime now) {
        for(int i=2;i<events.size();i++) {
            var trigger=events.get(i);
            if(events.get(i-2).isAfter(trigger.minusDays(30)) && now.isBefore(trigger.plusDays(7))) return false;
        }
        return true;
    }
}
