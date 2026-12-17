package campus.reservation.fulfillment;

import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
class ExpiryScan {
    private final BookingAccess access;
    private final Attendance attendance;
    ExpiryScan(BookingAccess access,Attendance attendance) { this.access=access; this.attendance=attendance; }
    @Scheduled(fixedDelay=60000)
    public void scan() {
        int count=expireDue();
        if(count>0) LoggerFactory.getLogger(ExpiryScan.class).info("Expired {} reservations",count);
    }
    int expireDue() {
        int count=0;
        var cutoff=access.now();
        long cursor=0;
        while(true) {
            var ids=access.db.queryForList("select id from reservation where status='PENDING' and least(checkin_deadline,end_at)<=? and id>? order by id limit 200",Long.class,cutoff,cursor);
            for(long id:ids) {
                try { if(attendance.expire(id,cutoff)) count++; }
                catch(RuntimeException e) { LoggerFactory.getLogger(ExpiryScan.class).warn("Expiry failed for reservation {}",id,e); }
                cursor=id;
            }
            if(ids.size()<200) return count;
        }
    }
}
