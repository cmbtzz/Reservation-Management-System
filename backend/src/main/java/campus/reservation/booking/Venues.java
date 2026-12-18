package campus.reservation.booking;

import campus.reservation.contract.*;
import campus.reservation.web.BusinessException;
import org.springframework.http.HttpStatus;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
public class Venues {
    public record Building(@NotBlank @Size(max=80) String name) {}
    public record Room(@Positive long buildingId,@NotBlank @Size(max=80) String name,@NotBlank @Size(max=20) String floor,@Pattern(regexp="OPEN|CLOSED") @NotNull String status, @Size(max=160) String location) {}
    public record Seat(@Positive long roomId,@NotBlank @Size(max=32) String seatNo,@Pattern(regexp="AVAILABLE|MAINTENANCE") @NotNull String status, List<String> attributes) {}
    public record Rule(@Min(1) @Max(7) int weekday,@NotNull LocalTime startTime,@NotNull LocalTime endTime,@NotNull LocalDate effectiveFrom) {}
    private final JdbcTemplate db;
    private final Bookings bookings;
    private final AuditPort audit;
    private final SeatAttributes attributes;
    Venues(JdbcTemplate db,Bookings bookings,AuditPort audit,SeatAttributes attributes){this.attributes=attributes;this.db=db;this.bookings=bookings;this.audit=audit;}
    private long inserted(){return db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);}
    private void lockRoom(long id){
        if(db.queryForList("SELECT id FROM study_room WHERE id=? AND deleted_at IS NULL FOR UPDATE",id).isEmpty()) throw Bookings.missing();
    }
    private void lockSeats(long id){
        db.queryForList("SELECT id FROM seat WHERE room_id=? AND deleted_at IS NULL ORDER BY id FOR UPDATE",id);
    }
    private void rejectAffected(long room, Long seat, List<Rule> rules){
        var rows=db.queryForList("""
            SELECT r.id,r.reservation_no AS reservationNo,s.seat_no AS seatNo,
                   r.start_at AS startAt,r.end_at AS endAt
            FROM reservation r JOIN seat s ON s.id=r.seat_id
            WHERE s.room_id=? AND (? IS NULL OR s.id=?) AND r.status IN ('PENDING','IN_USE')
            AND r.end_at>? ORDER BY r.id
            """,room,seat,seat,LocalDateTime.now(Bookings.ZONE));
        var conflicts=new ArrayList<Map<String,Object>>();
        for(var row:rows){
            var start=(LocalDateTime)row.get("startAt");
            var end=(LocalDateTime)row.get("endAt");
            if(rules!=null){
                var affected=rules.stream().filter(r->r.weekday==start.getDayOfWeek().getValue()
                        && !start.toLocalDate().isBefore(r.effectiveFrom)).toList();
                if(affected.isEmpty() || affected.stream().anyMatch(r->!r.startTime.isAfter(start.toLocalTime())
                        && !r.endTime.isBefore(end.toLocalTime()))) continue;
            }
            row.put("startAt",start.atZone(Bookings.ZONE).toOffsetDateTime());
            row.put("endAt",end.atZone(Bookings.ZONE).toOffsetDateTime());
            conflicts.add(row);
        }
        if(!conflicts.isEmpty()) throw new BusinessException(HttpStatus.CONFLICT,"ACTIVE_RESERVATIONS",
            "变更影响已有预约："+String.join("、",conflicts.stream().map(r->r.get("reservationNo").toString()).toList()),
            Map.of("affectedReservations",conflicts));
    }
    @Transactional(readOnly=true)
    public Map<String,Object> inventory(){
        bookings.actor(Role.ADMIN);
        return Map.of("buildings",db.queryForList("SELECT id,name FROM building WHERE deleted_at IS NULL ORDER BY name"),
            "rooms",db.queryForList(Bookings.ROOMS+" ORDER BY r.building_id,r.id"),
            "seats",attributes.decode(db.queryForList("SELECT id,seat_no AS seatNo,room_id AS roomId,status,attributes FROM seat WHERE deleted_at IS NULL ORDER BY room_id,seat_no")),
            "rules",db.queryForList("SELECT room_id AS roomId,weekday,start_time AS startTime,end_time AS endTime,valid_from AS effectiveFrom,valid_until AS effectiveUntil FROM opening_rule WHERE (valid_until IS NULL OR valid_until>CURRENT_DATE) AND room_id IN (SELECT id FROM study_room WHERE deleted_at IS NULL) ORDER BY room_id,weekday,valid_from"));
    }
    public Map<String,Long> building(Long id,Building x){
        var actor=bookings.actor(Role.ADMIN);
        if(id==null){db.update("INSERT INTO building(name) VALUES (?)",x.name);id=inserted();}
        else {
            if(db.queryForList("SELECT id FROM building WHERE id=? AND deleted_at IS NULL FOR UPDATE",id).isEmpty())throw Bookings.missing();
            db.update("UPDATE building SET name=? WHERE id=?",x.name,id);
        }
        audit.record(actor,"SAVE","building",id,x.name);return Map.of("id",id);
    }
    public Map<String,Long> room(Long id,Room x){
        var actor=bookings.actor(Role.ADMIN);
        if(db.queryForList("SELECT id FROM building WHERE id=? AND deleted_at IS NULL FOR SHARE",x.buildingId).isEmpty())throw Bookings.missing();
        if(id==null){
            db.update("INSERT INTO study_room(building_id,name,floor,status,location) VALUES (?,?,?,?,?)",x.buildingId,x.name,x.floor,x.status,x.location);id=inserted();
        }else{
            lockRoom(id);lockSeats(id);
            var old=db.queryForObject("SELECT status FROM study_room WHERE id=?",String.class,id);
            if(!old.equals(x.status)){
                if(x.status.equals("CLOSED"))rejectAffected(id,null,null);
                var now=LocalDateTime.now(Bookings.ZONE);
                if(x.status.equals("CLOSED"))db.update("UPDATE seat_availability_period p JOIN seat s ON s.id=p.seat_id SET p.available_until=? WHERE s.room_id=? AND p.available_until IS NULL",now,id);
                else db.update("INSERT INTO seat_availability_period(seat_id,available_from) SELECT id,? FROM seat WHERE room_id=? AND deleted_at IS NULL AND status='AVAILABLE'",now,id);
            }
            db.update("UPDATE study_room SET building_id=?,name=?,floor=?,status=?,location=COALESCE(?,location) WHERE id=?",x.buildingId,x.name,x.floor,x.status,x.location,id);
        }
        audit.record(actor,"SAVE","study_room",id,x.name);return Map.of("id",id);
    }
    public Map<String,Long> seat(Long id,Seat x){
        var actor=bookings.actor(Role.ADMIN);lockRoom(x.roomId);
        boolean roomOpen="OPEN".equals(db.queryForObject("SELECT status FROM study_room WHERE id=?",String.class,x.roomId));
        String old=null;
        if(id==null){db.update("INSERT INTO seat(room_id,seat_no,status,attributes) VALUES (?,?,?,?)",x.roomId,x.seatNo,x.status,attributes.encode(x.attributes));id=inserted();}
        else{
            var rows=db.queryForList("SELECT status FROM seat WHERE id=? AND room_id=? AND deleted_at IS NULL FOR UPDATE",String.class,id,x.roomId);
            if(rows.isEmpty())throw Bookings.bad("座位不属于该房间");old=rows.get(0);
            if(!old.equals(x.status) && "MAINTENANCE".equals(x.status))rejectAffected(x.roomId,id,null);
            db.update("UPDATE seat SET seat_no=?,status=?,attributes=COALESCE(?,attributes) WHERE id=?",x.seatNo,x.status,attributes.encode(x.attributes),id);
        }
        if(roomOpen && !x.status.equals(old)){
            var now=LocalDateTime.now(Bookings.ZONE);
            if("AVAILABLE".equals(x.status))db.update("INSERT INTO seat_availability_period(seat_id,available_from) VALUES (?,?)",id,now);
            else db.update("UPDATE seat_availability_period SET available_until=? WHERE seat_id=? AND available_until IS NULL",now,id);
        }
        audit.record(actor,"SAVE","seat",id,x.seatNo);return Map.of("id",id);
    }
    // Lock the same parent row used by child creation before testing whether it is empty.
    public void deleteBuilding(long id) {
        var actor=bookings.actor(Role.ADMIN);
        var names=db.queryForList("SELECT name FROM building WHERE id=? AND deleted_at IS NULL FOR UPDATE",String.class,id);
        if(names.isEmpty()) throw Bookings.missing();
        if(!db.queryForList("SELECT id FROM study_room WHERE building_id=? AND deleted_at IS NULL LIMIT 1",id).isEmpty())
            throw Bookings.conflict("BUILDING_NOT_EMPTY","楼栋内还有自习室，请先移走或删除自习室。");
        db.update("UPDATE building SET deleted_at=? WHERE id=?",LocalDateTime.now(Bookings.ZONE),id);
        audit.record(actor,"DELETE","building",id,names.get(0));
    }

    public void deleteRoom(long id) {
        var actor=bookings.actor(Role.ADMIN);
        lockRoom(id);
        if(!db.queryForList("SELECT id FROM seat WHERE room_id=? AND deleted_at IS NULL LIMIT 1",id).isEmpty())
            throw Bookings.conflict("ROOM_NOT_EMPTY","自习室内还有座位，请先删除座位。");
        var name=db.queryForObject("SELECT name FROM study_room WHERE id=?",String.class,id);
        db.update("UPDATE study_room SET deleted_at=?,status='CLOSED' WHERE id=?",LocalDateTime.now(Bookings.ZONE),id);
        audit.record(actor,"DELETE","study_room",id,name);
    }

    public void deleteSeat(long id) {
        var actor=bookings.actor(Role.ADMIN);
        var rooms=db.queryForList("SELECT room_id FROM seat WHERE id=? AND deleted_at IS NULL",Long.class,id);
        if(rooms.isEmpty()) throw Bookings.missing();
        long room=rooms.get(0);
        lockRoom(room);
        var numbers=db.queryForList("SELECT seat_no FROM seat WHERE id=? AND deleted_at IS NULL FOR UPDATE",String.class,id);
        if(numbers.isEmpty()) throw Bookings.missing();
        rejectAffected(room,id,null);
        var now=LocalDateTime.now(Bookings.ZONE);
        db.update("UPDATE seat_availability_period SET available_until=? WHERE seat_id=? AND available_until IS NULL",now,id);
        db.update("UPDATE seat SET deleted_at=?,status='MAINTENANCE' WHERE id=?",now,id);
        audit.record(actor,"DELETE","seat",id,numbers.get(0));
    }

    // Each submitted weekday replaces its schedule from effectiveFrom onwards.
    static List<Rule> normalize(List<Rule> input,LocalDate today){
        var sorted=new ArrayList<>(input);
        sorted.sort(Comparator.comparingInt(Rule::weekday).thenComparing(Rule::startTime));
        var result=new ArrayList<Rule>();
        for(var rule:sorted){
            if(!rule.startTime.isBefore(rule.endTime) || rule.effectiveFrom.isBefore(today)
                    || rule.startTime.getNano()!=0 || rule.endTime.getNano()!=0)
                throw Bookings.bad("开放区间或生效日期无效");
            if(!result.isEmpty()){
                var prev=result.get(result.size()-1);
                if(prev.weekday==rule.weekday){
                    if(!prev.effectiveFrom.equals(rule.effectiveFrom)) throw Bookings.bad("同一星期的时段须使用同一生效日期");
                    if(prev.endTime.isAfter(rule.startTime)) throw Bookings.bad("同一天的开放时段不得重叠");
                    if(prev.endTime.equals(rule.startTime)){
                        result.set(result.size()-1,new Rule(rule.weekday,prev.startTime,rule.endTime,rule.effectiveFrom));
                        continue;
                    }
                }
            }
            result.add(rule);
        }
        return result;
    }

    public void replaceRules(long room,List<Rule> input){
        var actor=bookings.actor(Role.ADMIN);
        lockRoom(room);
        lockSeats(room);
        var now=LocalDateTime.now(Bookings.ZONE);
        var today=now.toLocalDate();
        var rules=normalize(input,today);
        rejectAffected(room,null,rules);
        int previousDay=0;
        for(var x:rules){
            if(previousDay!=x.weekday){
                if(x.effectiveFrom.equals(today) && x.weekday==today.getDayOfWeek().getValue()){
                    var past=db.queryForObject("""
                        SELECT COUNT(*) FROM opening_rule WHERE room_id=? AND weekday=? AND valid_from<=?
                        AND (valid_until IS NULL OR valid_until>?) AND start_time<?
                        """,Integer.class,room,x.weekday,today,today,now.toLocalTime());
                    if(past>0 || x.startTime.isBefore(now.toLocalTime()))
                        throw Bookings.bad("当日已开始的开放时段须保留，请选择未来日期");
                }
                db.update("DELETE FROM opening_rule WHERE room_id=? AND weekday=? AND valid_from>=?",room,x.weekday,x.effectiveFrom);
                db.update("""
                    UPDATE opening_rule SET valid_until=? WHERE room_id=? AND weekday=?
                    AND valid_from<? AND (valid_until IS NULL OR valid_until>?)
                    """,x.effectiveFrom,room,x.weekday,x.effectiveFrom,x.effectiveFrom);
                previousDay=x.weekday;
            }
            db.update("INSERT INTO opening_rule(room_id,weekday,start_time,end_time,valid_from) VALUES (?,?,?,?,?)",
                room,x.weekday,x.startTime,x.endTime,x.effectiveFrom);
            audit.record(actor,"OPENING_RULE","study_room",room,x.toString());
        }
    }
}
