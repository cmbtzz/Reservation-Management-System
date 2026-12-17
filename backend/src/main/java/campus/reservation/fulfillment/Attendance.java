package campus.reservation.fulfillment;

import campus.reservation.contract.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import java.time.*;
import campus.reservation.web.BusinessException;
import org.springframework.http.HttpStatus;
import static campus.reservation.fulfillment.BookingAccess.*;
import static campus.reservation.contract.ReservationStatus.*;

@Service
public class Attendance {
    private static final int CODE_MINUTES=5;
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
    private String lockRoom(long room) {
        return access.db.queryForList("select status from study_room where id=? for update",String.class,room)
            .stream().findFirst().orElseThrow(BookingAccess::missing);
    }

    private record CodeWindow(String hash, LocalDateTime start, LocalDateTime end, boolean automatic) {}

    public record DoorCode(String status, String code, OffsetDateTime validUntil, OffsetDateTime serverTime) {}

    @Transactional
    public DoorCode doorCode(long room) {
        Actor admin=access.actor(Role.ADMIN);
        String status=lockRoom(room);
        var now=access.now();
        var zone=access.clock.getZone();
        var serverTime=now.atZone(zone).toOffsetDateTime();

        boolean hasArrivals="OPEN".equals(status) && Boolean.TRUE.equals(access.db.queryForObject("""
            select exists (
                select 1 from seat s join reservation r on r.seat_id=s.id
                where s.room_id=? and r.status='PENDING' and r.start_at<=?
                and r.checkin_deadline>? and r.end_at>?
            )
            """,Boolean.class,room,now,now,now));
        if(!hasArrivals) return new DoorCode("WAITING",null,null,serverTime);

        var next=now.plusMinutes(CODE_MINUTES);
        var existing=access.db.query("""
            select code_hash,valid_from,valid_until,automatic from checkin_code
            where room_id=? and valid_until>? and valid_from<? order by valid_from limit 1
            """,(row,i)->new CodeWindow(row.getString(1),row.getObject(2,LocalDateTime.class),
                row.getObject(3,LocalDateTime.class),row.getBoolean(4)),room,now,next)
            .stream().findFirst();
        if(existing.isPresent()) {
            var window=existing.get();
            var until=window.end.atZone(zone).toOffsetDateTime();
            if(!window.automatic) return new DoorCode("MANUAL",null,until,serverTime);
            String code=codes.forWindow(room,window.start);
            if(!codes.matches(room,code,window.hash))
                throw conflict("CODE_KEY_CHANGED","签到码密钥已更新，请待本轮签到码过期");
            return new DoorCode("ACTIVE",code,until,serverTime);
        }

        String code=codes.forWindow(room,now);
        access.db.update("""
            insert into checkin_code(room_id,code_hash,valid_from,valid_until,automatic) values(?,?,?,?,true)
            """,room,codes.digest(room,code),now,next);
        audit.record(admin,"ISSUE_DOOR_CODE","ROOM",room,"自动签发五分钟签到码");
        return new DoorCode("ACTIVE",code,next.atZone(zone).toOffsetDateTime(),serverTime);
    }

    @Transactional
    public Map<String,OffsetDateTime> issue(long room,String code,OffsetDateTime from,OffsetDateTime until) {
        Actor admin=access.actor(Role.ADMIN);
        codeFormat(code);
        lockRoom(room);
        var now=access.now();
        var zone=access.clock.getZone();
        if((from==null)!=(until==null)) throw invalid("请同时提供签到码生效和失效时间");
        var start=from==null ? now : from.atZoneSameInstant(zone).toLocalDateTime();
        var end=until==null ? now.plusMinutes(CODE_MINUTES) : until.atZoneSameInstant(zone).toLocalDateTime();
        if(!Duration.between(start,end).equals(Duration.ofMinutes(CODE_MINUTES)) || !end.isAfter(now)
                || start.getNano()%1000!=0 || start.getYear()<1000 || end.getYear()>9999)
            throw invalid("签到码须有效五分钟且尚未过期，时间精度最多为微秒");
        if (!access.db.queryForList("select id from checkin_code where room_id=? and valid_until>? and valid_from<? for update",Long.class,room,start,end).isEmpty())
            throw conflict("CODE_ACTIVE","房间已有有效签到码");
        access.db.update("insert into checkin_code(room_id,code_hash,valid_from,valid_until) values(?,?,?,?)",room,codes.digest(room,code),start,end);
        audit.record(admin,"SET_CODE","ROOM",room,"设置五分钟签到码");
        return Map.of("validFrom",start.atZone(zone).toOffsetDateTime(),"validUntil",end.atZone(zone).toOffsetDateTime());
    }
    @Transactional
    public Map<String,Object> checkIn(long id,String code,String reason,boolean manual) {
        Actor actor=access.actor(manual?Role.ADMIN:Role.STUDENT);
        var b=access.lock(id);
        if (!manual && b.user()!=actor.userId()) throw forbidden();
        var now=access.now();
        if(manual && (reason==null || reason.isBlank() || reason.length()>1000)) throw invalid("请填写现场核验原因（最多 1000 字）");
        if(manual && "IN_USE".equals(b.status())) {
            var signed=access.db.queryForObject("select checked_in_at from check_in where reservation_id=? for share",LocalDateTime.class,id);
            return b.view("IN_USE",signed);
        }
        if (!"PENDING".equals(b.status()) || now.isBefore(b.start()) || !now.isBefore(b.cutoff())) throw conflict("WINDOW_CLOSED","预约状态或时间不允许签到");
        if (!manual) {
            codes.check(actor.userId());
            if(code==null || !code.matches("[0-9]{6}")) throw wrongCode(actor.userId());
            var hashes=access.db.queryForList("select code_hash from checkin_code where room_id=? and valid_from<=? and valid_until>? for share",String.class,b.room(),now,now);
            if (hashes.size()!=1 || !codes.matches(b.room(),code,hashes.get(0))) {
                throw wrongCode(actor.userId());
            }
            codes.clear(actor.userId());
        }
        states.updateStatus(id,PENDING,IN_USE);
        access.db.update("insert into check_in(reservation_id,checked_in_at,method,operator_id) values(?,?,?,?)",id,now,manual?"MANUAL":"CODE",actor.userId());
        if(manual) audit.record(actor,"MANUAL_CHECK_IN","RESERVATION",id,reason);
        else audit.record(actor,"CHECK_IN","RESERVATION",id,"现场签到");
        return b.view("IN_USE",now);
    }

    private BusinessException wrongCode(long user) {
        codes.failed(user);
        return new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_CODE","签到码错误或已过期");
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
        audit.record(actor,"CHECK_OUT","RESERVATION",id,"签退");
        return b.view("COMPLETED",now);
    }
    @Transactional
    public boolean expire(long id,LocalDateTime scanTime) {
        var b=access.lock(id);
        if (!"PENDING".equals(b.status()) || scanTime.isBefore(b.cutoff())) return false;
        states.updateStatus(id,PENDING,NO_SHOW);
        access.db.update("insert into violation(reservation_id,occurred_at) values(?,?)",id,b.cutoff());
        access.db.update("insert into violation_event(violation_id,action,created_at) values(last_insert_id(),'CREATE_CANDIDATE',?)",access.now());
        return true;
    }
}
