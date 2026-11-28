package campus.reservation.fulfillment;

import campus.reservation.web.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
class AttendanceController {
    private final Attendance service;
    AttendanceController(Attendance service) { this.service=service; }
    record Code(String code) {}
    record Manual(String reason) {}
    @PutMapping("/admin/rooms/{id}/check-in-code")
    ApiResponse<?> issue(@PathVariable long id,@RequestBody Code input,HttpServletRequest req) {
        service.issue(id,input.code());
        return ApiResponse.success(Map.of(),TraceFilter.id(req));
    }
    @PostMapping("/reservations/{id}/check-in")
    ApiResponse<?> checkIn(@PathVariable long id,@RequestBody Code input,HttpServletRequest req) {
        return ApiResponse.success(service.checkIn(id,input.code(),null,false),TraceFilter.id(req));
    }
    @PostMapping("/admin/reservations/{id}/manual-check-in")
    ApiResponse<?> manual(@PathVariable long id,@RequestBody Manual input,HttpServletRequest req) {
        return ApiResponse.success(service.checkIn(id,null,input.reason(),true),TraceFilter.id(req));
    }
    @PostMapping("/reservations/{id}/check-out")
    ApiResponse<?> checkOut(@PathVariable long id,HttpServletRequest req) {
        return ApiResponse.success(service.checkOut(id),TraceFilter.id(req));
    }
}
