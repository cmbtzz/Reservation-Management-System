package campus.reservation.fulfillment;

import campus.reservation.identity.Accounts;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.time.*;
import java.util.*;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="RMS_BOOKING_MYSQL_TEST",matches="true")
class WorkflowTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired Accounts accounts;
    @Autowired Attendance attendance;
    @Autowired RoomCodes codes;
    @Autowired Clock clock;
    private static final String API="/api/v1";
    private String admin,student;
    private long room,seat,user;
    private LocalDate date;

    JsonNode call(String token,MockHttpServletRequestBuilder request,Object data,int expected) throws Exception {
        request.header("Authorization","Bearer "+token);
        if(data!=null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(data));
        var response=mvc.perform(request).andReturn().getResponse();
        var result=json.readTree(response.getContentAsByteArray());
        assertEquals(expected,response.getStatus(),result.toString());
        assertTrue(result.hasNonNull("traceId"));
        return result;
    }

    @BeforeEach void createVenue() throws Exception {
        String key=UUID.randomUUID().toString();
        long operator=accounts.register(key+"a",key,"admin");
        db.update("UPDATE user_account SET role='ADMIN' WHERE id=?",operator);
        user=accounts.register(key,key,"student");
        admin=accounts.login(key+"a",key).token();
        student=accounts.login(key,key).token();
        date=LocalDate.now(clock).plusDays(1);
        long building=call(admin,post(API+"/admin/buildings"),Map.of("name",key),201).at("/data/id").asLong();
        room=call(admin,post(API+"/admin/rooms"),Map.of("buildingId",building,"name","Study","floor","1",
            "location","east","status","OPEN"),201).at("/data/id").asLong();
        seat=call(admin,post(API+"/admin/seats"),Map.of("roomId",room,"seatNo","A01","status","AVAILABLE",
            "attributes",List.of("window","power")),201).at("/data/id").asLong();
    }

    Map<String,Object> rule(String start,String end) {
        return Map.of("weekday",date.getDayOfWeek().getValue(),"effectiveFrom",date,"startTime",start,"endTime",end);
    }

    @Test void availabilityAndAtomicRuleReplacement() throws Exception {
        String path=API+"/admin/rooms/"+room+"/opening-rules";
        call(admin,put(path),rule("08:00","18:00"),200);
        call(admin,put(path),List.of(rule("08:00","12:00"),rule("11:00","16:00")),400);
        call(admin,put(path),List.of(rule("08:00","12:00"),rule("14:00","18:00")),200);
        String start=date+"T16:30:00+08:00",end=date+"T17:30:00+08:00";
        var rooms=call(student,get(API+"/rooms").param("startAt",start).param("endAt",end),null,200).get("data");
        var current=rooms.findParents("capacity").stream().filter(r->r.get("id").asLong()==room).findFirst().orElseThrow();
        assertTrue(current.get("openForSlot").asBoolean());
        assertEquals(2,current.get("openingHours").size());
        assertEquals(1,current.get("capacity").asInt());
        assertEquals("east",current.get("location").asText());
        String seats=API+"/rooms/"+room+"/seats";
        var query=get(seats).param("startAt",start).param("endAt",end).param("attributes","power,window");
        assertEquals("AVAILABLE",call(student,query,null,200).at("/data/0/status").asText());
        assertTrue(call(student,get(seats).param("startAt",start).param("endAt",end)
            .param("attributes","quiet"),null,200).get("data").isEmpty());
        assertEquals("CLOSED",call(student,get(seats).param("startAt",date+"T11:30:00+08:00")
            .param("endAt",date+"T14:30:00+08:00"),null,200).at("/data/0/status").asText());
        var booking=call(student,post(API+"/reservations"),Map.of("startAt",start,"endAt",end,"seatId",seat),201);
        var conflict=call(admin,put(path),rule("08:00","17:00"),409);
        assertEquals(booking.at("/data/id"),conflict.at("/data/affectedReservations/0/id"));
        assertEquals("OCCUPIED",call(student,query,null,200).at("/data/0/status").asText());
        String cancel=API+"/reservations/"+booking.at("/data/id")+"/cancel";
        call(student,post(cancel),null,200);
        call(student,post(cancel),null,200);
        call(admin,put(path),rule("08:00","17:00"),200);
        assertEquals("CLOSED",call(student,query,null,200).at("/data/0/status").asText());
        call(student,get(API+"/rooms").param("startAt","invalid"),null,400);
    }

    JsonNode scheduleSeat(String token) throws Exception {
        var rooms=call(token,get(API+"/rooms/schedule").param("date",date.toString()),null,200).get("data");
        var item=rooms.findParents("capacity").stream().filter(r->r.get("id").asLong()==room).findFirst().orElseThrow();
        return item.at("/seats/0");
    }

    @Test void scheduleShowsOnlyActiveIntervalsAndHidesOtherStudents() throws Exception {
        call(admin,put(API+"/admin/rooms/"+room+"/opening-rules"),rule("07:00","22:00"),200);
        var first=pending(date.atTime(14,30));
        pending(date.atTime(16,0));
        var key=UUID.randomUUID().toString();
        accounts.register(key,key,"other");
        String peer=accounts.login(key,key).token();
        var own=scheduleSeat(student);
        assertEquals(seat,own.get("id").asLong());
        assertTrue(own.at("/occupied/0/mine").asBoolean());
        var other=scheduleSeat(peer).get("occupied");
        assertEquals(2,other.size());
        assertEquals(3,other.get(0).size());
        assertFalse(other.get(0).get("mine").asBoolean());
        assertEquals(LocalTime.of(14,30),LocalTime.parse(other.at("/0/start").asText()));
        assertEquals(LocalTime.of(15,30),LocalTime.parse(other.at("/0/end").asText()));
        call(student,post(API+"/reservations/"+first+"/cancel"),null,200);
        assertEquals(1,scheduleSeat(peer).get("occupied").size());
        call(student,get(API+"/rooms/schedule").param("date",date.plusDays(7).toString()),null,400);
        call(admin,get(API+"/rooms/schedule").param("date",date.toString()),null,403);
    }

    long pending() { return pending(LocalDateTime.now(clock).minusMinutes(1)); }

    long pending(LocalDateTime start) {
        var key=UUID.randomUUID().toString();
        db.update("""
            INSERT INTO reservation(reservation_no,user_id,seat_id,start_at,end_at,checkin_deadline)
            VALUES(?,?,?,?,?,?)
            """,key,user,seat,start,start.plusHours(1),start.plusMinutes(15));
        return db.queryForObject("SELECT id FROM reservation WHERE reservation_no=?",Long.class,key);
    }

    void awaitIssued(int expected) {
        // No door display or administrator request participates in issuance.
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
            assertEquals(expected,db.queryForObject(
                "SELECT COUNT(*) FROM checkin_code WHERE room_id=? AND automatic",Integer.class,room)));
    }

    @Test void timedCodesAndAttendance() throws Exception {
        long id=pending();
        awaitIssued(1);
        String path=API+"/admin/rooms/"+room+"/door-code";
        String code=call(admin,get(path),null,200).at("/data/code").asText();
        String check=API+"/reservations/"+id;
        String wrong=code.equals("999999")?"000000":"999999";
        assertEquals("INVALID_CODE",call(student,post(check+"/check-in"),Map.of("code",wrong),400).get("code").asText());
        var signed=call(student,post(check+"/check-in"),Map.of("code",code),200);
        assertTrue(signed.get("data").hasNonNull("checkedInAt"));
        var manual=call(admin,post(API+"/admin/reservations/"+id+"/manual-check-in"),Map.of("reason","onsite"),200);
        assertEquals(signed.at("/data/checkedInAt"),manual.at("/data/checkedInAt"));
        assertTrue(call(student,post(check+"/check-out"),null,200).get("data").hasNonNull("checkedOutAt"));
        assertEquals("CODE",call(student,get(API+"/reservations/mine"),null,200).at("/data/0/checkInMethod").asText());
        call(student,get(API+"/admin/audit-logs"),null,403);
        call(student,get(API+"/admin/overview"),null,403);
        var overview=call(admin,get(API+"/admin/overview"),null,200).get("data");
        assertEquals(7,overview.get("heatmap").size());
        assertTrue(overview.get("rooms").size()>0);
        var log=call(admin,get(API+"/admin/audit-logs").param("targetType","RESERVATION").param("targetId",""+id),null,200);
        assertEquals(2,log.get("data").size());
    }

    @Test void doorCodeStartsWithRoomArrivalsAndRotates() throws Exception {
        String door=API+"/admin/rooms/"+room+"/door-code";
        long id=pending(LocalDateTime.now(clock).plusMinutes(10));
        call(student,get(door),null,403);
        var waiting=call(admin,get(door),null,200).get("data");
        assertEquals("WAITING",waiting.get("status").asText());
        assertTrue(waiting.get("code").isNull());
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM checkin_code WHERE room_id=?",Integer.class,room));

        var start=LocalDateTime.now(clock).minusMinutes(1);
        db.update("UPDATE reservation SET start_at=?,checkin_deadline=?,end_at=? WHERE id=?",
            start,start.plusMinutes(15),start.plusHours(1),id);
        awaitIssued(1);
        var first=call(admin,get(door),null,200).get("data");
        assertEquals("ACTIVE",first.get("status").asText());
        assertTrue(first.get("code").asText().matches("[0-9]{6}"));
        assertEquals(first.get("code"),call(admin,get(door),null,200).at("/data/code"));
        assertEquals(300,db.queryForObject("SELECT TIMESTAMPDIFF(SECOND,valid_from,valid_until) FROM checkin_code WHERE room_id=?",Integer.class,room));
        assertEquals(1,db.queryForObject("""
            SELECT COUNT(*) FROM audit_log WHERE target_type='ROOM' AND target_id=?
            AND action='ISSUE_DOOR_CODE' AND operator_id IS NULL
            """,Integer.class,room));

        db.update("UPDATE checkin_code SET valid_from=?,valid_until=? WHERE room_id=?",
            start.minusMinutes(5),start,room);
        awaitIssued(2);
        var rotated=call(admin,get(door),null,200).get("data");
        assertEquals("ACTIVE",rotated.get("status").asText());
        call(student,post(API+"/reservations/"+id+"/check-in"),Map.of("code",rotated.get("code").asText()),200);
        assertEquals("WAITING",call(admin,get(door),null,200).at("/data/status").asText());
    }

    @Test void retiredManualCodesCannotBlockOrAuthorizeCheckIn() throws Exception {
        String path=API+"/admin/rooms/"+room;
        call(admin,put(path+"/check-in-code"),Map.of("code","012345"),404);
        call(admin,post(path+"/door-code"),null,405);
        var now=LocalDateTime.now(clock);
        db.update("INSERT INTO checkin_code(room_id,code_hash,valid_from,valid_until,automatic) VALUES(?,?,?,?,false)",
            room,codes.digest(room,"012345"),now.minusMinutes(1),now.plusMinutes(4));
        long id=pending();
        awaitIssued(1);
        String active=call(admin,get(path+"/door-code"),null,200).at("/data/code").asText();
        String sign=API+"/reservations/"+id+"/check-in";
        if (!active.equals("012345")) call(student,post(sign),Map.of("code","012345"),400);
        call(student,post(sign),Map.of("code",active),200);
    }

    @Test void candidateFailureRollsBackExpiry() {
        long id=pending();
        var deadline=db.queryForObject("SELECT checkin_deadline FROM reservation WHERE id=?",LocalDateTime.class,id);
        db.update("INSERT INTO violation(reservation_id,occurred_at) VALUES (?,?)",id,deadline);
        assertThrows(org.springframework.dao.DuplicateKeyException.class,()->attendance.expire(id,deadline));
        assertEquals("PENDING",db.queryForObject("SELECT status FROM reservation WHERE id=?",String.class,id));
        assertNull(db.queryForObject("SELECT released_at FROM reservation WHERE id=?",LocalDateTime.class,id));
    }

    @Test void candidateAndAppealHistory() throws Exception {
        long id=pending();
        var deadline=db.queryForObject("SELECT checkin_deadline FROM reservation WHERE id=?",LocalDateTime.class,id);
        assertFalse(attendance.expire(id,deadline.minusSeconds(1)));
        assertTrue(attendance.expire(id,deadline));
        assertFalse(attendance.expire(id,deadline.plusMinutes(1)));
        long violation=db.queryForObject("SELECT id FROM violation WHERE reservation_id=?",Long.class,id);
        String mine=API+"/violations/"+violation, review=API+"/admin/violations/"+violation;
        call(student,post(mine+"/appeal"),Map.of("text","first"),200);
        call(admin,post(review+"/review"),Map.of("decision","RETURN_FOR_INFO","reason","more"),200);
        call(student,post(mine+"/appeal"),Map.of("text","second"),200);
        call(admin,post(review+"/review"),Map.of("decision","KEEP","reason","verified"),200);
        var events=call(student,get(mine+"/events"),null,200).get("data");
        assertEquals(5,events.size());
        assertEquals("CREATE_CANDIDATE",events.get(0).get("action").asText());
        assertTrue(events.get(4).get("operatorId").isNull());
        assertTrue(call(admin,get(review+"/events"),null,200).at("/data/4/operatorId").isNumber());
    }
}
