package campus.reservation.fulfillment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.http.HttpStatus;
import campus.reservation.web.BusinessException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

@Component
class RoomCodes {
    private record Attempts(int count,Instant until) {}
    private final ConcurrentHashMap<Long,Attempts> failures=new ConcurrentHashMap<>();
    private final byte[] key;
    private final byte[] generationKey;
    private final Clock clock;
    RoomCodes(@Value("${RMS_JWT_SECRET}") String secret, Clock clock) {
        this.clock=clock;
        key=mac(secret.getBytes(StandardCharsets.UTF_8),"reservation/room-check-in/v1");
        generationKey=mac(secret.getBytes(StandardCharsets.UTF_8),"reservation/door-display/v1");
    }
    private static byte[] mac(byte[] key,String value) {
        try {
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key,"HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch(java.security.GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    String digest(long room,String code) { return HexFormat.of().formatHex(mac(key,room+":"+code)); }
    String forWindow(long room, LocalDateTime start) {
        long value=Integer.toUnsignedLong(ByteBuffer.wrap(mac(generationKey,room+":"+start)).getInt());
        return String.format(Locale.ROOT,"%06d",value%1_000_000);
    }
    boolean matches(long room,String code,String stored) {
        return MessageDigest.isEqual(digest(room,code).getBytes(StandardCharsets.US_ASCII),stored.getBytes(StandardCharsets.US_ASCII));
    }
    void check(long user) {
        var entry=failures.get(user);
        if(entry!=null && entry.count>=5 && clock.instant().isBefore(entry.until))
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS,"CODE_RATE_LIMIT","尝试次数过多，请稍后再试");
    }
    void failed(long user) {
        var now=clock.instant();
        failures.compute(user,(id,old)->old==null || !now.isBefore(old.until)
            ?new Attempts(1,now.plusSeconds(60)):new Attempts(old.count+1,old.until));
    }
    void clear(long user) { failures.remove(user); }
    @Scheduled(fixedDelay=60000)
    void prune() { failures.entrySet().removeIf(e->!clock.instant().isBefore(e.getValue().until)); }
}
