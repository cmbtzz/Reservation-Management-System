package campus.reservation.booking;

import campus.reservation.contract.*;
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
    public record Room(@Positive long buildingId,@NotBlank @Size(max=80) String name,@NotBlank @Size(max=20) String floor,@Pattern(regexp="OPEN|CLOSED") @NotNull String status) {}
    public record Seat(@Positive long roomId,@NotBlank @Size(max=32) String seatNo,@Pattern(regexp="AVAILABLE|MAINTENANCE") @NotNull String status) {}
    public record Rule(@Min(1) @Max(7) int weekday,@NotNull LocalTime startTime,@NotNull LocalTime endTime,@NotNull LocalDate effectiveFrom) {}
    private final JdbcTemplate db;
    private final Bookings bookings;
    private final AuditPort audit;
    Venues(JdbcTemplate db,Bookings bookings,AuditPort audit){this.db=db;this.bookings=bookings;this.audit=audit;}
    private long inserted(){return db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);}
    private void lockRoom(long id){
        if(db.queryForList("SELECT id FROM study_room WHERE id=? FOR UPDATE",id).isEmpty()) throw Bookings.missing();
    }
    private void lockSeats(long id){
        db.queryForList("SELECT id FROM seat WHERE room_id=? ORDER BY id FOR UPDATE",id);
    }
    private void rejectAffected(long room, Long seat, Rule rule){
        String sql="SELECT r.reservation_no FROM reservation r JOIN seat s ON s.id=r.seat_id WHERE s.room_id=? AND r.status IN ('PENDING','IN_USE') AND r.end_at>?";
        List<Object> args=new ArrayList<>(List.of(room,LocalDateTime.now(Bookings.ZONE)));
        if(seat!=null){sql+=" AND s.id=?";args.add(seat);}
        if(rule!=null){
            sql+=" AND WEEKDAY(r.start_at)+1=? AND DATE(r.start_at)>=? AND (TIME(r.start_at)<? OR TIME(r.end_at)>?)";
            args.addAll(List.of(rule.weekday,rule.effectiveFrom,rule.startTime,rule.endTime));
        }
        var conflicts=db.queryForList(sql+" ORDER BY r.id",String.class,args.toArray());
        if(!conflicts.isEmpty()) throw Bookings.conflict("ACTIVE_RESERVATIONS","变更影响已有预约："+String.join("、",conflicts));
    }
    @Transactional(readOnly=true)
    public Map<String,Object> inventory(){
        bookings.actor(Role.ADMIN);
        return Map.of("buildings",db.queryForList("SELECT id,name FROM building ORDER BY name"),
            "rooms",db.queryForList("SELECT id,name,building_id AS buildingId,floor,status FROM study_room ORDER BY building_id,id"),
            "seats",db.queryForList("SELECT id,seat_no AS seatNo,room_id AS roomId,status FROM seat ORDER BY room_id,seat_no"),
            "rules",db.queryForList("SELECT room_id AS roomId,weekday,start_time AS startTime,end_time AS endTime,valid_from AS effectiveFrom,valid_until AS effectiveUntil FROM opening_rule WHERE valid_until IS NULL OR valid_until>CURRENT_DATE ORDER BY room_id,weekday,valid_from"));
    }
    public Map<String,Long> building(Long id,Building x){
        var actor=bookings.actor(Role.ADMIN);
        if(id==null){db.update("INSERT INTO building(name) VALUES (?)",x.name);id=inserted();}
        else {
            if(db.queryForList("SELECT id FROM building WHERE id=? FOR UPDATE",id).isEmpty())throw Bookings.missing();
            db.update("UPDATE building SET name=? WHERE id=?",x.name,id);
        }
        audit.record(actor,"SAVE","building",id,x.name);return Map.of("id",id);
    }
    public Map<String,Long> room(Long id,Room x){
        var actor=bookings.actor(Role.ADMIN);
        if(db.queryForList("SELECT id FROM building WHERE id=?",x.buildingId).isEmpty())throw Bookings.missing();
        if(id==null){
            db.update("INSERT INTO study_room(building_id,name,floor,status) VALUES (?,?,?,?)",x.buildingId,x.name,x.floor,x.status);id=inserted();
        }else{
            lockRoom(id);lockSeats(id);
            var old=db.queryForObject("SELECT status FROM study_room WHERE id=?",String.class,id);
            if(!old.equals(x.status)){
                if(x.status.equals("CLOSED"))rejectAffected(id,null,null);
                var now=LocalDateTime.now(Bookings.ZONE);
                if(x.status.equals("CLOSED"))db.update("UPDATE seat_availability_period p JOIN seat s ON s.id=p.seat_id SET p.available_until=? WHERE s.room_id=? AND p.available_until IS NULL",now,id);
                else db.update("INSERT INTO seat_availability_period(seat_id,available_from) SELECT id,? FROM seat WHERE room_id=? AND status='AVAILABLE'",now,id);
            }
            db.update("UPDATE study_room SET building_id=?,name=?,floor=?,status=? WHERE id=?",x.buildingId,x.name,x.floor,x.status,id);
        }
        audit.record(actor,"SAVE","study_room",id,x.name);return Map.of("id",id);
    }
    public Map<String,Long> seat(Long id,Seat x){
        var actor=bookings.actor(Role.ADMIN);lockRoom(x.roomId);
        boolean roomOpen="OPEN".equals(db.queryForObject("SELECT status FROM study_room WHERE id=?",String.class,x.roomId));
        String old=null;
        if(id==null){db.update("INSERT INTO seat(room_id,seat_no,status) VALUES (?,?,?)",x.roomId,x.seatNo,x.status);id=inserted();}
        else{
            var rows=db.queryForList("SELECT status FROM seat WHERE id=? AND room_id=? FOR UPDATE",String.class,id,x.roomId);
            if(rows.isEmpty())throw Bookings.bad("座位不属于该房间");old=rows.get(0);
            if(!old.equals(x.status) && "MAINTENANCE".equals(x.status))rejectAffected(x.roomId,id,null);
            db.update("UPDATE seat SET seat_no=?,status=? WHERE id=?",x.seatNo,x.status,id);
        }
        if(roomOpen && !x.status.equals(old)){
            var now=LocalDateTime.now(Bookings.ZONE);
            if("AVAILABLE".equals(x.status))db.update("INSERT INTO seat_availability_period(seat_id,available_from) VALUES (?,?)",id,now);
            else db.update("UPDATE seat_availability_period SET available_until=? WHERE seat_id=? AND available_until IS NULL",now,id);
        }
        audit.record(actor,"SAVE","seat",id,x.seatNo);return Map.of("id",id);
    }
    public void rule(long room,Rule x){
        var actor=bookings.actor(Role.ADMIN);
        var today=LocalDate.now(Bookings.ZONE);
        if(!x.startTime.isBefore(x.endTime)||x.effectiveFrom.isBefore(today))throw Bookings.bad("开放区间或生效日期无效");
        lockRoom(room);lockSeats(room);
        if(x.effectiveFrom.equals(today) && x.weekday==today.getDayOfWeek().getValue()){
            var now=LocalTime.now(Bookings.ZONE);
            var past=db.queryForObject("SELECT COUNT(*) FROM opening_rule WHERE room_id=? AND weekday=? AND valid_from<=? AND (valid_until IS NULL OR valid_until>?) AND start_time<?",Integer.class,room,x.weekday,today,today,now);
            if(past>0 || x.startTime.isBefore(now))throw Bookings.bad("当日已开始的开放时段须保留，请选择未来日期");
        }
        rejectAffected(room,null,x);
        db.update("DELETE FROM opening_rule WHERE room_id=? AND weekday=? AND valid_from>=?",room,x.weekday,x.effectiveFrom);
        db.update("UPDATE opening_rule SET valid_until=? WHERE room_id=? AND weekday=? AND valid_from<? AND (valid_until IS NULL OR valid_until>?)",x.effectiveFrom,room,x.weekday,x.effectiveFrom,x.effectiveFrom);
        db.update("INSERT INTO opening_rule(room_id,weekday,start_time,end_time,valid_from) VALUES (?,?,?,?,?)",room,x.weekday,x.startTime,x.endTime,x.effectiveFrom);
        audit.record(actor,"OPENING_RULE","study_room",room,x.toString());
    }
}


