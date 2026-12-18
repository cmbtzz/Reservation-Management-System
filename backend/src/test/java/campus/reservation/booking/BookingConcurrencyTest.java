package campus.reservation.booking;

import campus.reservation.contract.*;
import campus.reservation.web.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@DirtiesContext // Stop the scheduler with the mocked AuditPort before other tests use this database.
@EnabledIfEnvironmentVariable(named="RMS_BOOKING_MYSQL_TEST",matches="true")
class BookingConcurrencyTest {
    @Autowired Bookings bookings;
    @Autowired JdbcTemplate db;
    @MockitoBean IdentityPort identity;
    @MockitoBean EligibilityPort eligibility;
    @MockitoBean AuditPort audit;
    final ThreadLocal<Long> actor=new ThreadLocal<>();

    @Test void serializesSeatAndUserConflictsAndAcceptsAdjacentSlots() throws Exception {
        when(identity.currentActor()).thenAnswer(inv->new Actor(actor.get(),Role.STUDENT));
        when(eligibility.canReserve(anyLong())).thenReturn(true);
        String run=UUID.randomUUID().toString();
        for(int n=1;n<=2;n++)db.update("INSERT INTO user_account(account,password_hash,name,role) VALUES (?,'test','test','STUDENT')",run+n);
        db.update("INSERT INTO building(name) VALUES (?)",run);
        long building=db.queryForObject("SELECT id FROM building WHERE name=?",Long.class,run);
        db.update("INSERT INTO study_room(building_id,name) VALUES (?,'test')",building);
        long room=db.queryForObject("SELECT id FROM study_room WHERE building_id=?",Long.class,building);
        db.update("INSERT INTO seat(room_id,seat_no) VALUES (?,'a'),(?,'b')",room,room);
        var seats=db.queryForList("SELECT id FROM seat WHERE room_id=? ORDER BY id",Long.class,room);
        var users=db.queryForList("SELECT id FROM user_account WHERE account IN (?,?) ORDER BY id",Long.class,run+"1",run+"2");
        LocalDate day=LocalDate.now(Bookings.ZONE).plusDays(1);
        db.update("INSERT INTO opening_rule(room_id,weekday,start_time,end_time,valid_from) VALUES (?,?,'08:00','18:00',?)",room,day.getDayOfWeek().getValue(),day);
        var first=new Bookings.Slot(day.atTime(12,0),day.atTime(12,5));
        assertEquals(Set.of("OK","SEAT_CONFLICT"),race(users.get(0),seats.get(0),users.get(1),seats.get(0),first));
        assertEquals(first.end(),db.queryForObject("SELECT checkin_deadline FROM reservation WHERE seat_id=?",LocalDateTime.class,seats.get(0)));
        var next=new Bookings.Slot(first.end(),first.end().plusHours(1));
        assertEquals(Set.of("OK","USER_CONFLICT"),race(users.get(0),seats.get(0),users.get(0),seats.get(1),next));
        assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM reservation WHERE seat_id IN (?,?)",Integer.class,seats.get(0),seats.get(1)));
    }
    Set<String> race(long u1,long s1,long u2,long s2,Bookings.Slot slot) throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2);
        CyclicBarrier start=new CyclicBarrier(2);
        try {
            Future<String> a=pool.submit(()->book(u1,s1,slot,start));
            Future<String> b=pool.submit(()->book(u2,s2,slot,start));
            return new HashSet<>(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS)));
        } finally {pool.shutdownNow();}
    }
    String book(long user,long seat,Bookings.Slot slot,CyclicBarrier start) throws Exception {
        actor.set(user);
        try {start.await(10,TimeUnit.SECONDS);bookings.create(seat,slot);return "OK";}
        catch(BusinessException ex){return ex.code();}
        finally{actor.remove();}
    }
}


