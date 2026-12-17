package campus.reservation.fulfillment;

import campus.reservation.contract.*;
import campus.reservation.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;

@Component
class BookingAccess {
    final JdbcTemplate db;
    final Clock clock;
    final IdentityPort identity;
    BookingAccess(JdbcTemplate db, Clock clock, IdentityPort identity) {
        this.db=db; this.clock=clock; this.identity=identity;
    }
    LocalDateTime now() { return LocalDateTime.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS); }
    Actor actor(Role role) {
        Actor a=identity.currentActor();
        if (a.role()!=role) throw forbidden();
        return a;
    }
    static BusinessException forbidden() { return new BusinessException(HttpStatus.FORBIDDEN,"FORBIDDEN","无权执行此操作"); }
    static BusinessException missing() { return new BusinessException(HttpStatus.NOT_FOUND,"NOT_FOUND","记录不存在"); }
    static BusinessException conflict(String code,String msg) { return new BusinessException(HttpStatus.CONFLICT,code,msg); }
    static BusinessException invalid(String msg) { return new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_INPUT",msg); }
    record Booking(long id,long user,long seat,long room,String number,LocalDateTime start,LocalDateTime end,LocalDateTime deadline,String status) {
        LocalDateTime cutoff() { return deadline.isBefore(end) ? deadline : end; }
        Map<String,Object> view(String state,LocalDateTime time) {
            ZoneId zone=ZoneId.of("Asia/Shanghai");
            return Map.of("id",id,"seatId",seat,"reservationNo",number,"status",state,
                "checkinDeadline",cutoff().atZone(zone).toOffsetDateTime(),
                "IN_USE".equals(state)?"checkedInAt":"checkedOutAt",time.atZone(zone).toOffsetDateTime(),
                "startAt",start.atZone(zone).toOffsetDateTime(),"endAt",end.atZone(zone).toOffsetDateTime());
        }
    }
    Booking lock(long id) {
        var key=db.query("select user_id,seat_id from reservation where id=?",(r,i)->new long[]{r.getLong(1),r.getLong(2)},id)
            .stream().findFirst().orElseThrow(BookingAccess::missing);
        db.queryForObject("select id from user_account where id=? for update",Long.class,key[0]);
        long room=db.queryForObject("select room_id from seat where id=? for update",Long.class,key[1]);
        return db.queryForObject("select * from reservation where id=? for update",(r,i)->new Booking(id,key[0],key[1],room,r.getString("reservation_no"),
            r.getTimestamp("start_at").toLocalDateTime(),r.getTimestamp("end_at").toLocalDateTime(),
            r.getTimestamp("checkin_deadline").toLocalDateTime(),r.getString("status")),id);
    }
}
