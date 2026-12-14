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
    record Item(long id,long reservationId,String reservationNo,String status,String appealStatus,String lastReason) {}
    public List<Item> list(boolean admin) {
        Actor a=access.actor(admin?Role.ADMIN:Role.STUDENT);
        return access.db.query("""
            select v.id,v.reservation_id,r.reservation_no,v.status,v.appeal_status,
                (select reason from violation_event e where e.violation_id=v.id order by e.id desc limit 1) last_reason
            from violation v join reservation r on r.id=v.reservation_id
            where (? or r.user_id=?) order by v.occurred_at desc,v.id desc
            """,(rs,i)->new Item(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6)),admin,a.userId());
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
                case "CONFIRM" -> { status="CONFIRMED"; appeal="PENDING".equals(appeal)?"RESOLVED":"NONE"; }
                case "REVOKE" -> { status="REVOKED"; appeal="RESOLVED"; }
                case "SUPPLEMENT" -> { if(!"PENDING".equals(appeal)) throw conflict("STATE_CONFLICT","没有待处理申诉"); appeal="SUPPLEMENT"; }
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
