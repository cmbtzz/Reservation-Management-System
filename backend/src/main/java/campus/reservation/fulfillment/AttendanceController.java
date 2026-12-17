package campus.reservation.fulfillment;

import campus.reservation.web.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/v1")
class AttendanceController {
    private final Attendance service;
    AttendanceController(Attendance service) { this.service=service; }
    record Code(String code) {}
    record Issue(String code,OffsetDateTime validFrom,OffsetDateTime validUntil) {}
    record Manual(String reason) {}
    @PostMapping("/admin/rooms/{id}/door-code")
    ResponseEntity<ApiResponse<Attendance.DoorCode>> doorCode(@PathVariable long id,HttpServletRequest req) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(ApiResponse.success(service.doorCode(id),TraceFilter.id(req)));
    }
    @PutMapping("/admin/rooms/{id}/check-in-code")
    ApiResponse<?> issue(@PathVariable long id,@RequestBody Issue input,HttpServletRequest req) {
        return ApiResponse.success(service.issue(id,input.code(),input.validFrom(),input.validUntil()),TraceFilter.id(req));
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
