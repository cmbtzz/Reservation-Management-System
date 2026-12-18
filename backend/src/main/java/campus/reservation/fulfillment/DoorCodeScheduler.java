package campus.reservation.fulfillment;

import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class DoorCodeScheduler {
    private final BookingAccess access;
    private final Attendance attendance;

    DoorCodeScheduler(BookingAccess access, Attendance attendance) {
        this.access=access;
        this.attendance=attendance;
    }

    @Scheduled(fixedDelay=1000)
    void scan() {
        var now=access.now();
        var rooms=access.db.queryForList("""
            SELECT DISTINCT s.room_id
            FROM reservation r JOIN seat s ON s.id=r.seat_id JOIN study_room m ON m.id=s.room_id
            WHERE r.status='PENDING' AND r.start_at<=? AND r.checkin_deadline>? AND r.end_at>?
              AND m.status='OPEN' AND NOT EXISTS (
                  SELECT 1 FROM checkin_code c WHERE c.room_id=s.room_id AND c.automatic
                  AND c.valid_from<=? AND c.valid_until>?
              )
            """,Long.class,now,now,now,now,now);
        for (long room : rooms) {
            try {
                attendance.issueIfDue(room);
            } catch (RuntimeException e) {
                LoggerFactory.getLogger(DoorCodeScheduler.class).warn("Door code failed for room {}",room,e);
            }
        }
    }
}
