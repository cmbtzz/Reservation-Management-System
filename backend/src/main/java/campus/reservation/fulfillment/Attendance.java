package campus.reservation.fulfillment;

import campus.reservation.contract.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import java.time.LocalDateTime;
import static campus.reservation.fulfillment.BookingAccess.*;
import static campus.reservation.contract.ReservationStatus.*;

@Service
public class Attendance {
    private final BookingAccess access;
    private final IReservationState states;
    private final AuditPort audit;
    private final RoomCodes codes;
    Attendance(BookingAccess access,IReservationState states,AuditPort audit,RoomCodes codes) {
        this.access=access; this.states=states; this.audit=audit; this.codes=codes;
    }
    static void codeFormat(String code) {
        if (code==null || !code.matches("[0-9]{6}")) throw invalid("请输入六位数字签到码");
    }
    @Transactional
    public void issue(long room,String code) {
        Actor admin=access.actor(Role.ADMIN);
        codeFormat(code);
        if (access.db.queryForList("select id from study_room where id=? for update",Long.class,room).isEmpty()) throw missing();
        var now=access.now();
        if (!access.db.queryForList("select id from checkin_code where room_id=? and valid_until>? and valid_from<? for update",Long.class,room,now,now.plusMinutes(5)).isEmpty())
            throw conflict("CODE_ACTIVE","房间已有有效签到码");
        access.db.update("insert into checkin_code(room_id,code_hash,valid_from,valid_until) values(?,?,?,?)",room,codes.digest(room,code),now,now.plusMinutes(5));
        audit.record(admin,"SET_CODE","ROOM",room,"设置五分钟签到码");
    }
    @Transactional
    public Map<String,Object> checkIn(long id,String code,String reason,boolean manual) {
        Actor actor=access.actor(manual?Role.ADMIN:Role.STUDENT);
        var b=access.lock(id);
        if (!manual && b.user()!=actor.userId()) throw forbidden();
        var now=access.now();
        if (!"PENDING".equals(b.status()) || now.isBefore(b.start()) || !now.isBefore(b.deadline())) throw conflict("WINDOW_CLOSED","预约状态或时间不允许签到");
        if (manual) {
            if(reason==null || reason.isBlank() || reason.length()>1000) throw invalid("请填写现场核验原因（最多 1000 字）");
        } else {
            codes.check(actor.userId());
            codeFormat(code);
            var hashes=access.db.queryForList("select code_hash from checkin_code where room_id=? and valid_from<=? and valid_until>? for share",String.class,b.room(),now,now);
            if (hashes.size()!=1 || !codes.matches(b.room(),code,hashes.get(0))) {
                codes.failed(actor.userId());
                throw invalid("签到码错误或已过期");
            }
            codes.clear(actor.userId());
        }
        states.updateStatus(id,PENDING,IN_USE);
        access.db.update("insert into check_in(reservation_id,checked_in_at,method,operator_id) values(?,?,?,?)",id,now,manual?"MANUAL":"CODE",actor.userId());
        if(manual) audit.record(actor,"MANUAL_CHECK_IN","RESERVATION",id,reason);
        return b.view("IN_USE");
    }
    @Transactional
    public Map<String,Object> checkOut(long id) {
        Actor actor=access.actor(Role.STUDENT);
        var b=access.lock(id);
        if (actor.userId()!=b.user()) throw forbidden();
        states.updateStatus(id,IN_USE,COMPLETED);
        var now=access.now();
        if(access.db.update("update check_in set checked_out_at=? where reservation_id=? and checked_out_at is null",now,id)!=1)
            throw conflict("STATE_CONFLICT","缺少有效签到记录");
        access.db.update("update reservation set released_at=? where id=?",now,id);
        return b.view("COMPLETED");
    }
    @Transactional
    public void expire(long id) {
        var b=access.lock(id);
        if (!"PENDING".equals(b.status()) || access.now().isBefore(b.deadline())) return;
        states.updateStatus(id,PENDING,NO_SHOW);
        access.db.update("update reservation set released_at=? where id=?",b.deadline(),id);
        access.db.update("insert into violation(reservation_id,occurred_at) values(?,?)",id,b.deadline());
    }
}
