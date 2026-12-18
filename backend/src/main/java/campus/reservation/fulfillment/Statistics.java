package campus.reservation.fulfillment;

import campus.reservation.contract.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static campus.reservation.fulfillment.BookingAccess.invalid;

@Service
class Statistics {
    private final BookingAccess access;
    Statistics(BookingAccess access) { this.access=access; }
    record Slot(String slot,long seatMinutes) {}
    record Report(Double reservationRate,Double checkInRate,List<Slot> popularSlots,long noShowCount) {
        String csv() {
            StringBuilder s=new StringBuilder("metric,value\r\nreservationRate,").append(reservationRate==null?"":reservationRate)
                .append("\r\ncheckInRate,").append(checkInRate==null?"":checkInRate)
                .append("\r\nnoShowCount,").append(noShowCount).append("\r\n");
            if(reservationRate==null) s.append("reservationRateStatus,无数据\r\n");
            if(checkInRate==null) s.append("checkInRateStatus,无数据\r\n");
            s.append("slot,seatMinutes\r\n");
            for(var slot:popularSlots) s.append(slot.slot()).append(',').append(slot.seatMinutes()).append("\r\n");
            return s.toString();
        }
    }
    record Use(LocalDateTime start,LocalDateTime end,LocalDateTime release,LocalDateTime deadline,LocalDateTime signed) {}
    record Open(int weekday,LocalTime start,LocalTime end,LocalDate since,LocalDate until,LocalDateTime available,LocalDateTime unavailable) {}
    static LocalDateTime min(LocalDateTime a,LocalDateTime b) { return a.isBefore(b)?a:b; }
    static LocalDateTime max(LocalDateTime a,LocalDateTime b) { return a.isAfter(b)?a:b; }
    static java.time.LocalDateTime nullableTime(java.sql.ResultSet r,int col) throws java.sql.SQLException {
        return r.getObject(col,LocalDateTime.class);
    }
    @Transactional(readOnly=true)
    public Report summarize(Long room,LocalDate from,LocalDate to) {
        access.actor(Role.ADMIN);
        if(from.getYear()<1000 || to.getYear()>9998 || from.isAfter(to) || to.isAfter(from.plusYears(1))) throw invalid("请选择一年以内的有效日期范围");
        var lower=from.atStartOfDay(); var upper=to.plusDays(1).atStartOfDay();
        var usage=usage(room,lower,upper);
        var openings=access.db.query("""
            select o.weekday,o.start_time,o.end_time,o.valid_from,o.valid_until,p.available_from,p.available_until
            from opening_rule o join seat s on s.room_id=o.room_id join seat_availability_period p on p.seat_id=s.id
            where (? is null or s.room_id=?) and o.valid_from<=? and (o.valid_until is null or o.valid_until>?)
            and p.available_from<? and (p.available_until is null or p.available_until>?)
            """,(r,i)->new Open(r.getInt(1),r.getObject(2,LocalTime.class),r.getObject(3,LocalTime.class),
                r.getObject(4,LocalDate.class),r.getObject(5,LocalDate.class),nullableTime(r,6),nullableTime(r,7)),room,room,to,from,upper,lower);
        return aggregate(lower,upper,access.now(),usage,openings);
    }

    private List<Use> usage(Long room,LocalDateTime lower,LocalDateTime upper) {
        return access.db.query("""
            select r.start_at,r.end_at,r.released_at,r.checkin_deadline,c.checked_in_at from reservation r
            join seat s on s.id=r.seat_id left join check_in c on c.reservation_id=r.id
            where (? is null or s.room_id=?) and r.start_at<? and r.end_at>? and r.status<>'CANCELLED'
            """,(r,i)->new Use(nullableTime(r,1),nullableTime(r,2),nullableTime(r,3),nullableTime(r,4),nullableTime(r,5)),room,room,upper,lower);
    }

    record RoomUsage(long roomId,String roomName,long openSeats,long inUse,Double utilization) {}
    record DailySlots(LocalDate date,List<Slot> slots) {}
    record Overview(long todayReservations,long checkedInStudents,long pendingReviews,Double utilization,
                    List<RoomUsage> rooms,List<DailySlots> heatmap) {}

    @Transactional(readOnly=true)
    public Overview overview() {
        access.actor(Role.ADMIN);
        var now=access.now();
        var today=now.toLocalDate();
        var lower=today.atStartOfDay();
        var upper=lower.plusDays(1);
        var totals=access.db.queryForMap("""
            SELECT COUNT(*) AS bookings, COUNT(DISTINCT IF(c.id IS NULL,NULL,r.user_id)) AS students
            FROM reservation r LEFT JOIN check_in c ON c.reservation_id=r.id
            WHERE r.status<>'CANCELLED' AND r.start_at>=? AND r.start_at<?
            """,lower,upper);
        long pending=access.db.queryForObject("""
            SELECT COUNT(*) FROM violation WHERE appeal_status='PENDING'
            OR (status='CANDIDATE' AND appeal_status='NONE')
            """,Long.class);
        var rooms=access.db.query("""
            SELECT rm.id,rm.name,COUNT(s.id),COUNT(r.id)
            FROM study_room rm
            LEFT JOIN seat s ON s.room_id=rm.id AND s.deleted_at IS NULL AND s.status='AVAILABLE' AND rm.status='OPEN'
                AND EXISTS (SELECT 1 FROM opening_rule o WHERE o.room_id=rm.id AND o.weekday=?
                    AND o.valid_from<=? AND (o.valid_until IS NULL OR o.valid_until>?)
                    AND o.start_time<=? AND o.end_time>?)
            LEFT JOIN reservation r ON r.seat_id=s.id AND r.status='IN_USE' AND r.start_at<=? AND r.end_at>?
            WHERE rm.deleted_at IS NULL
            GROUP BY rm.id,rm.name ORDER BY rm.id
            """,(rs,i)->new RoomUsage(rs.getLong(1),rs.getString(2),rs.getLong(3),rs.getLong(4),
                    rs.getLong(3)==0 ? null : (double)rs.getLong(4)/rs.getLong(3)),
            today.getDayOfWeek().getValue(),today,today,now.toLocalTime(),now.toLocalTime(),now,now);
        long open=rooms.stream().mapToLong(RoomUsage::openSeats).sum();
        long used=rooms.stream().mapToLong(RoomUsage::inUse).sum();
        var week=usage(null,lower.minusDays(6),upper);
        var heatmap=new ArrayList<DailySlots>();
        for(var day=lower.minusDays(6);day.isBefore(upper);day=day.plusDays(1)){
            var report=aggregate(day,day.plusDays(1),now,week,List.of());
            heatmap.add(new DailySlots(day.toLocalDate(),report.popularSlots()));
        }
        return new Overview(((Number)totals.get("bookings")).longValue(),((Number)totals.get("students")).longValue(),
            pending,open==0 ? null : (double)used/open,rooms,heatmap);
    }

    static Report aggregate(LocalDateTime lower,LocalDateTime upper,LocalDateTime now,List<Use> usage,List<Open> openings) {
        long capacity=0,occupied=0,arrived=0,due=0;
        Map<Integer,Long> buckets=new TreeMap<>();
        for(var day=lower.toLocalDate(); day.isBefore(upper.toLocalDate());day=day.plusDays(1)) {
            for(var rule:openings) {
                if(rule.weekday()!=day.getDayOfWeek().getValue() || day.isBefore(rule.since()) || (rule.until()!=null && !day.isBefore(rule.until()))) continue;
                var start=max(day.atTime(rule.start()),rule.available());
                var end=day.atTime(rule.end());
                if(rule.unavailable()!=null) end=min(end,rule.unavailable());
                capacity+=Math.max(0,Duration.between(start,end).toSeconds());
            }
        }
        for(var use:usage) {
            if(!use.start().isBefore(upper) || !use.end().isAfter(lower)) continue;
            var start=max(lower,use.start()); var end=min(upper,use.end());
            if(use.release()!=null) end=min(end,use.release());
            if(use.signed()==null && !now.isBefore(use.deadline())) end=min(end,use.deadline());
            occupied+=Math.max(0,Duration.between(start,end).toSeconds());
            if(!use.start().isBefore(lower) && !now.isBefore(use.deadline())) {
                due++; if(use.signed()!=null) arrived++;
            }
            if(use.signed()!=null) {
                for(var t=start;t.isBefore(end);) {
                    var next=min(t.toLocalDate().atTime(t.getHour(),0).plusHours(1),end);
                    buckets.merge(t.getHour(),Duration.between(t,next).toSeconds(),Long::sum);
                    t=next;
                }
            }
        }
        var slots=buckets.entrySet().stream().sorted(Map.Entry.<Integer,Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
            .map(e->new Slot("%02d:00".formatted(e.getKey()),e.getValue()/60)).toList();
        return new Report(capacity==0?null:(double)occupied/capacity,due==0?null:(double)arrived/due,slots,due-arrived);
    }
}
