package campus.reservation.booking;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
class SeatAttributes {
    private final ObjectMapper mapper;
    SeatAttributes(ObjectMapper mapper) { this.mapper=mapper; }

    String encode(List<String> tags) {
        if (tags==null) return null;
        if (tags.size()>20 || tags.stream().anyMatch(t -> t==null || t.isBlank() || t.length()>32))
            throw Bookings.bad("座位属性最多 20 项，每项 1 至 32 字");
        try {
            return mapper.writeValueAsString(tags.stream().map(String::strip).distinct().toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    List<Map<String,Object>> decode(List<Map<String,Object>> seats) {
        for (var seat : seats) {
            Object value=seat.get("attributes");
            try {
                seat.put("attributes",value==null ? List.of() : mapper.readTree(value.toString()));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("座位属性格式无效",e);
            }
        }
        return seats;
    }
}
