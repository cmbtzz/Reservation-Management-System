package campus.reservation.fulfillment;

import campus.reservation.contract.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static campus.reservation.fulfillment.BookingAccess.*;

@Service
class Violations {
    private final BookingAccess access;
    private final AuditPort audit;
    Violations(BookingAccess access,AuditPort audit) { this.access=access; this.audit=audit; }
    public List<Map<String,Object>> list(boolean admin) {
        Actor actor=access.actor(admin?Role.ADMIN:Role.STUDENT);
        return access.db.queryForList("""
            SELECT v.id,v.reservation_id AS reservationId,r.reservation_no AS reservationNo,
                   v.status,v.appeal_status AS appealStatus,
                   CONCAT(REPLACE(v.occurred_at,' ','T'),'+08:00') AS occurredAt,
                   rm.name AS roomName,rm.id AS roomId,s.seat_no AS seatNo,s.id AS seatId,
                   CONCAT(REPLACE(r.start_at,' ','T'),'+08:00') AS startAt,
                   CONCAT(REPLACE(r.end_at,' ','T'),'+08:00') AS endAt,
                   CONCAT(REPLACE(c.checked_in_at,' ','T'),'+08:00') AS checkedInAt,
                   (SELECT reason FROM violation_event e WHERE e.violation_id=v.id ORDER BY e.id DESC LIMIT 1) AS lastReason
            FROM violation v JOIN reservation r ON r.id=v.reservation_id
            JOIN seat s ON s.id=r.seat_id JOIN study_room rm ON rm.id=s.room_id
            LEFT JOIN check_in c ON c.reservation_id=r.id
            WHERE (? OR r.user_id=?) ORDER BY v.occurred_at DESC,v.id DESC
            """,admin,actor.userId());
    }

    public List<Map<String,Object>> events(long id,boolean admin) {
        var actor=access.actor(admin?Role.ADMIN:Role.STUDENT);
        if(access.db.queryForList("""
            SELECT v.id FROM violation v JOIN reservation r ON r.id=v.reservation_id
            WHERE v.id=? AND (? OR r.user_id=?)
            """,Long.class,id,admin,actor.userId()).isEmpty()) throw missing();
        return access.db.queryForList("""
            SELECT id,action,reason,CASE WHEN ? THEN operator_id END AS operatorId,
                   CONCAT(REPLACE(created_at,' ','T'),'+08:00') AS createdAt
            FROM violation_event WHERE violation_id=? ORDER BY id
            """,admin,id);
    }

    @Transactional
    public Map<String,String> act(long id,boolean admin,String decision,String reason) {
        Actor a=access.actor(admin?Role.ADMIN:Role.STUDENT);
        if (reason==null || reason.isBlank() || reason.length()>1000) throw invalid("说明须为 1 至 1000 字");
        var owners=access.db.queryForList("select user_id from reservation r join violation v on v.reservation_id=r.id where v.id=?",Long.class,id);
        if(owners.isEmpty()) throw missing();
        long user=owners.get(0);
        if(!admin && a.userId()!=user) throw forbidden();
        access.db.queryForObject("select id from user_account where id=? for update",Long.class,user);
        var state=access.db.queryForMap("select status,appeal_status from violation where id=? for update",id);
        String status=state.get("status").toString(), appeal=state.get("appeal_status").toString();
        if("REVOKED".equals(status)) throw conflict("STATE_CONFLICT","该记录已撤销");
        if(admin) {
            if(!"PENDING".equals(appeal) && !("CANDIDATE".equals(status) && "NONE".equals(appeal)))
                throw conflict("STATE_CONFLICT","当前记录无需复核");
            switch(decision==null?"":decision) {
                case "CONFIRM", "KEEP" -> { status="CONFIRMED"; appeal="PENDING".equals(appeal)?"RESOLVED":"NONE"; }
                case "REVOKE" -> { status="REVOKED"; appeal="RESOLVED"; }
                case "SUPPLEMENT", "RETURN_FOR_INFO" -> { if(!"PENDING".equals(appeal)) throw conflict("STATE_CONFLICT","没有待处理申诉"); appeal="SUPPLEMENT"; }
                default -> throw invalid("未知复核决定");
            }
        } else {
            if(!Set.of("NONE","SUPPLEMENT").contains(appeal)) throw conflict("STATE_CONFLICT","该申诉已提交或已处理");
            decision="APPEAL"; appeal="PENDING";
        }
        access.db.update("update violation set status=?,appeal_status=? where id=?",status,appeal,id);
        access.db.update("insert into violation_event(violation_id,action,operator_id,reason,created_at) values(?,?,?,?,?)",id,decision,a.userId(),reason.strip(),access.now());
        audit.record(a,decision,"VIOLATION",id,reason.strip());
        return Map.of("status",status,"appealStatus",appeal);
    }
}
