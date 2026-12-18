package campus.reservation.booking;

import campus.reservation.contract.*;
import campus.reservation.web.BusinessException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;

@Service
public class Bookings implements IReservationState {
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final JdbcTemplate db;
    private final ObjectProvider<EligibilityPort> eligibility;
    private final IdentityPort identity;
    private final AuditPort audit;
    private final SeatAttributes attributes;
    private final Clock clock;
    Bookings(JdbcTemplate db, ObjectProvider<EligibilityPort> eligibility, IdentityPort identity, AuditPort audit, SeatAttributes attributes, Clock clock) {
        this.attributes=attributes; this.clock=clock;
        this.db=db; this.eligibility=eligibility; this.identity=identity; this.audit=audit;
    }
    static BusinessException conflict(String code,String msg) { return new BusinessException(HttpStatus.CONFLICT,code,msg); }
    static BusinessException bad(String msg) { return new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_INPUT",msg); }
    static BusinessException missing() { return new BusinessException(HttpStatus.NOT_FOUND,"NOT_FOUND","记录不存在"); }
    Actor actor(Role role) {
        Actor a=identity.currentActor();
        if(a.role()!=role) throw new BusinessException(HttpStatus.FORBIDDEN,"FORBIDDEN","没有此操作权限");
        return a;
    }
    record Slot(LocalDateTime start,LocalDateTime end) {
        LocalDateTime deadline() { return end.isBefore(start.plusMinutes(15)) ? end : start.plusMinutes(15); }
        static Slot of(OffsetDateTime from,OffsetDateTime to) {
            if(from==null || to==null) throw bad("请选择起止时刻");
            if(from.getNano()%1000!=0 || to.getNano()%1000!=0) throw bad("时间精度最多为微秒");
            var start=from.atZoneSameInstant(ZONE).toLocalDateTime();
            var end=to.atZoneSameInstant(ZONE).toLocalDateTime();
            var now=LocalDateTime.now(ZONE);
            if(start.isBefore(now) || !start.isBefore(end) || !start.toLocalDate().equals(end.toLocalDate())
               || start.toLocalDate().isAfter(now.toLocalDate().plusDays(7)) || Duration.between(start,end).compareTo(Duration.ofHours(4))>0)
                throw bad("请选择未来七天内同日、最多四小时的时段");
            return new Slot(start,end);
        }
    }
    private boolean opens(long room,Slot t) {
        return db.queryForObject("""
            SELECT COUNT(*) FROM opening_rule g JOIN study_room r ON r.id=g.room_id
            WHERE r.id=? AND r.deleted_at IS NULL AND r.status='OPEN' AND g.weekday=? AND g.valid_from<=?
            AND (g.valid_until IS NULL OR g.valid_until>?) AND g.start_time<=? AND g.end_time>=?
            """,Integer.class,room,t.start.getDayOfWeek().getValue(),t.start.toLocalDate(),t.start.toLocalDate(),t.start.toLocalTime(),t.end.toLocalTime())>0;
    }
    static final String ROOMS="""
        SELECT r.id,r.name,r.building_id AS buildingId,b.name AS buildingName,r.status,r.floor,r.location,
        (SELECT COUNT(*) FROM seat s WHERE s.room_id=r.id AND s.deleted_at IS NULL) AS capacity
        FROM study_room r JOIN building b ON b.id=r.building_id
        WHERE r.deleted_at IS NULL AND b.deleted_at IS NULL
        """;

    @Transactional(readOnly=true)
    public List<Map<String,Object>> rooms(Long building,Slot t) {
        identity.currentActor();
        return roomsOn(building,t==null ? LocalDate.now(clock) : t.start.toLocalDate(),t);
    }

    private List<Map<String,Object>> roomsOn(Long building,LocalDate date,Slot t) {
        var rooms=db.queryForList(ROOMS+" AND (? IS NULL OR r.building_id=?) ORDER BY r.building_id,r.id",building,building);
        if(rooms.isEmpty()) return rooms;
        var hours=db.queryForList("""
            SELECT g.room_id AS roomId,g.start_time AS startTime,g.end_time AS endTime
            FROM opening_rule g JOIN study_room r ON r.id=g.room_id
            WHERE r.deleted_at IS NULL AND (? IS NULL OR r.building_id=?) AND g.weekday=? AND g.valid_from<=?
            AND (g.valid_until IS NULL OR g.valid_until>?) ORDER BY g.room_id,g.start_time
            """,building,building,date.getDayOfWeek().getValue(),date,date);
        Map<Long,List<Map<String,Object>>> byRoom=new HashMap<>();
        for(var h:hours) byRoom.computeIfAbsent(((Number)h.get("roomId")).longValue(),key->new ArrayList<>()).add(h);
        for(var room:rooms) {
            var periods=byRoom.getOrDefault(((Number)room.get("id")).longValue(),List.of());
            room.put("openingHours",periods);
            if(t!=null) room.put("openForSlot","OPEN".equals(room.get("status")) && periods.stream().anyMatch(p->
                !t.start.toLocalTime().isBefore(((java.sql.Time)p.get("startTime")).toLocalTime()) &&
                !t.end.toLocalTime().isAfter(((java.sql.Time)p.get("endTime")).toLocalTime())));
        }
        return rooms;
    }

    // The public seat schedule exposes intervals and ownership, never another student's identity.
    record Occupancy(LocalTime start, LocalTime end, boolean mine) {}

    @Transactional(readOnly=true)
    public List<Map<String,Object>> schedule(LocalDate date) {
        var student=actor(Role.STUDENT);
        var today=LocalDate.now(clock);
        if (date.isBefore(today) || date.isAfter(today.plusDays(7))) throw bad("请选择今天至第七天的日期");
        var rooms=roomsOn(null,date,null);
        Map<Long,List<Occupancy>> occupied=new HashMap<>();
        db.query("""
            SELECT seat_id,start_at,end_at,user_id=? FROM reservation
            WHERE status IN ('PENDING','IN_USE') AND start_at>=? AND start_at<?
            ORDER BY seat_id,start_at
            """, rs -> {
                occupied.computeIfAbsent(rs.getLong(1),k->new ArrayList<>()).add(new Occupancy(
                    rs.getObject(2,LocalDateTime.class).toLocalTime(),
                    rs.getObject(3,LocalDateTime.class).toLocalTime(),rs.getBoolean(4)));
            },student.userId(),date.atStartOfDay(),date.plusDays(1).atStartOfDay());
        var seats=attributes.decode(db.queryForList("""
            SELECT id,room_id AS roomId,seat_no AS seatNo,attributes,status FROM seat WHERE deleted_at IS NULL ORDER BY room_id,seat_no
            """));
        Map<Long,List<Map<String,Object>>> byRoom=new HashMap<>();
        for (var seat:seats) {
            seat.put("occupied",occupied.getOrDefault(((Number)seat.get("id")).longValue(),List.of()));
            byRoom.computeIfAbsent(((Number)seat.get("roomId")).longValue(),k->new ArrayList<>()).add(seat);
        }
        for (var room:rooms) room.put("seats",byRoom.getOrDefault(((Number)room.get("id")).longValue(),List.of()));
        return rooms;
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> seats(long room,Slot t,List<String> tags) {
        identity.currentActor();
        if(db.queryForObject("SELECT COUNT(*) FROM study_room WHERE id=? AND deleted_at IS NULL",Integer.class,room)==0) throw missing();
        return attributes.decode(db.queryForList("""
            SELECT s.id,s.seat_no AS seatNo,s.attributes,CASE WHEN s.status='MAINTENANCE' THEN 'MAINTENANCE'
            WHEN ?=0 THEN 'CLOSED' WHEN EXISTS(SELECT 1 FROM reservation r WHERE r.seat_id=s.id
            AND r.status IN ('PENDING','IN_USE') AND r.start_at<? AND r.end_at>?) THEN 'OCCUPIED'
            ELSE 'AVAILABLE' END AS status FROM seat s WHERE room_id=? AND s.deleted_at IS NULL
            AND (? OR JSON_CONTAINS(s.attributes,?)) ORDER BY seat_no
            """,opens(room,t),t.end,t.start,room,tags.isEmpty(),attributes.encode(tags)));
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> create(long seat,Slot t) {
        Actor a=actor(Role.STUDENT);
        var status=db.queryForObject("SELECT status FROM user_account WHERE id=? FOR UPDATE",String.class,a.userId());
        if(!"ACTIVE".equals(status)) throw new BusinessException(HttpStatus.FORBIDDEN,"ACCOUNT_DISABLED","账号已停用，请联系管理员");
        var locked=db.queryForList("SELECT room_id,status FROM seat WHERE id=? AND deleted_at IS NULL FOR UPDATE",seat);
        if(locked.isEmpty()) throw missing();
        if(t.start.isBefore(LocalDateTime.now(clock))) throw bad("预约开始时间已过，请重新选择");
        var s=locked.get(0);
        if(!"AVAILABLE".equals(s.get("status")) || !opens(((Number)s.get("room_id")).longValue(),t))
            throw conflict("ROOM_CLOSED","场地或座位未开放");
        EligibilityPort policy=eligibility.getIfAvailable();
        if(policy==null) throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE,"ELIGIBILITY_UNAVAILABLE","预约资格服务未就绪");
        if(!policy.canReserve(a.userId())) throw conflict("CREDIT_SUSPENDED","当前预约资格已暂停");
        String overlap=" AND status IN ('PENDING','IN_USE') AND start_at<? AND end_at>? LIMIT 1 FOR UPDATE";
        if(!db.queryForList("SELECT id FROM reservation WHERE user_id=?"+overlap,a.userId(),t.end,t.start).isEmpty())
            throw conflict("USER_CONFLICT","本时段已有预约");
        if(!db.queryForList("SELECT id FROM reservation WHERE seat_id=?"+overlap,seat,t.end,t.start).isEmpty())
            throw conflict("SEAT_CONFLICT","座位刚被预约，请重新选择");
        db.update("INSERT INTO reservation(reservation_no,user_id,seat_id,start_at,end_at,checkin_deadline) VALUES (?,?,?,?,?,?)",
            UUID.randomUUID().toString(),a.userId(),seat,t.start,t.end,t.deadline());
        long id=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        audit.record(a,"CREATE","reservation",id,"创建预约");
        return one(id);
    }
    private static final String DETAILS="""
        SELECT r.id,r.reservation_no AS reservationNo,r.seat_id AS seatId,s.seat_no AS seatNo,
        u.account,rm.id AS roomId,rm.name AS roomName,
        CONCAT(REPLACE(c.checked_in_at,' ','T'),'+08:00') AS checkedInAt,
        CONCAT(REPLACE(c.checked_out_at,' ','T'),'+08:00') AS checkedOutAt,c.method AS checkInMethod,
        CONCAT(REPLACE(r.start_at,' ','T'),'+08:00') AS startAt,
        CONCAT(REPLACE(r.end_at,' ','T'),'+08:00') AS endAt,
        CONCAT(REPLACE(r.checkin_deadline,' ','T'),'+08:00') AS checkinDeadline,r.status
        FROM reservation r JOIN user_account u ON u.id=r.user_id JOIN seat s ON s.id=r.seat_id
        JOIN study_room rm ON rm.id=s.room_id LEFT JOIN check_in c ON c.reservation_id=r.id
        """;
    private Map<String,Object> one(long id){return db.queryForMap(DETAILS+" WHERE r.id=?",id);}
    List<Map<String,Object>> list(boolean admin,String account,String no,ReservationStatus status,int page){
        Actor a=actor(admin?Role.ADMIN:Role.STUDENT);
        if(page<1) throw bad("页码必须大于零");
        return db.queryForList(DETAILS+" WHERE (?=1 OR r.user_id=?) AND (? IS NULL OR u.account=?) AND (? IS NULL OR r.reservation_no=?) AND (? IS NULL OR r.status=?) ORDER BY r.created_at DESC,r.id DESC LIMIT 50 OFFSET ?",
            admin,a.userId(),account,account,no,no,status==null?null:status.name(),status==null?null:status.name(),50L*(page-1));
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> cancel(long id){
        Actor a=actor(Role.STUDENT);
        db.queryForObject("SELECT id FROM user_account WHERE id=? FOR UPDATE",Long.class,a.userId());
        var rows=db.queryForList("SELECT seat_id FROM reservation WHERE id=? AND user_id=?",Long.class,id,a.userId());
        if(rows.isEmpty()) throw missing();
        db.queryForObject("SELECT id FROM seat WHERE id=? FOR UPDATE",Long.class,rows.get(0));
        var r=db.queryForMap("SELECT status,start_at FROM reservation WHERE id=? FOR UPDATE",id);
        if("CANCELLED".equals(r.get("status"))) return one(id);
        if(!"PENDING".equals(r.get("status"))) throw conflict("STATE_CONFLICT","仅待签到的预约可以取消");
        var start=db.queryForObject("SELECT start_at FROM reservation WHERE id=?",LocalDateTime.class,id);
        if(!LocalDateTime.now(clock).plusMinutes(30).isBefore(start)) throw conflict("CANCEL_TOO_LATE","距开始不足或等于三十分钟");
        updateStatus(id,ReservationStatus.PENDING,ReservationStatus.CANCELLED);
        audit.record(a,"CANCEL","reservation",id,"取消预约");return one(id);
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void updateStatus(long id,ReservationStatus expected,ReservationStatus target){
        boolean valid=expected==ReservationStatus.PENDING && Set.of(ReservationStatus.IN_USE,ReservationStatus.CANCELLED,ReservationStatus.NO_SHOW).contains(target)
            || expected==ReservationStatus.IN_USE && target==ReservationStatus.COMPLETED;
        if(!valid || db.update("""
            UPDATE reservation SET status=?, released_at=CASE WHEN ?='NO_SHOW' THEN LEAST(end_at,checkin_deadline)
            WHEN ? IN ('COMPLETED','CANCELLED') THEN ? ELSE released_at END WHERE id=? AND status=?
            """,target.name(),target.name(),target.name(),LocalDateTime.now(clock),id,expected.name())!=1)
            throw conflict("STATE_CONFLICT","预约状态已变化，请刷新");
    }
}
