package campus.reservation.booking;

import campus.reservation.contract.ReservationStatus;
import campus.reservation.web.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.OffsetDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
class BookingController {
    record Request(@Positive long seatId,@NotNull OffsetDateTime startAt,@NotNull OffsetDateTime endAt) {}
    private final Bookings bookings;
    private final Venues venues;
    private final HttpServletRequest http;
    BookingController(Bookings bookings,Venues venues,HttpServletRequest http){this.bookings=bookings;this.venues=venues;this.http=http;}
    private ApiResponse<?> ok(Object data){return ApiResponse.success(data,TraceFilter.id(http));}
    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<ApiResponse<?>> duplicate(){
        return ResponseEntity.status(409).body(new ApiResponse<>("DUPLICATE","名称或编号已存在",null,TraceFilter.id(http)));
    }
    @GetMapping("/rooms")
    ApiResponse<?> rooms(@RequestParam(required=false) Long buildingId){return ok(bookings.rooms(buildingId));}
    @GetMapping("/rooms/{id}/seats")
    ApiResponse<?> seats(@PathVariable long id,@RequestParam OffsetDateTime startAt,@RequestParam OffsetDateTime endAt){
        return ok(bookings.seats(id,Bookings.Slot.of(startAt,endAt)));
    }
    @PostMapping("/reservations") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> create(@Valid @RequestBody Request x){return ok(bookings.create(x.seatId,Bookings.Slot.of(x.startAt,x.endAt)));}
    @PostMapping("/reservations/{id}/cancel")
    ApiResponse<?> cancel(@PathVariable long id){return ok(bookings.cancel(id));}
    @GetMapping("/reservations/mine")
    ApiResponse<?> mine(@RequestParam(required=false) ReservationStatus status,@RequestParam(defaultValue="1") int page){
        return ok(bookings.list(false,null,null,status,page));
    }
    @GetMapping("/admin/reservations")
    ApiResponse<?> search(@RequestParam(required=false) String account,@RequestParam(required=false) String reservationNo,@RequestParam(required=false) ReservationStatus status,@RequestParam(defaultValue="1") int page){
        return ok(bookings.list(true,account,reservationNo,status,page));
    }
    @GetMapping("/admin/venues") ApiResponse<?> inventory(){return ok(venues.inventory());}
    @PostMapping("/admin/buildings") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> building(@Valid @RequestBody Venues.Building x){return ok(venues.building(null,x));}
    @PutMapping("/admin/buildings/{id}")
    ApiResponse<?> building(@PathVariable long id,@Valid @RequestBody Venues.Building x){return ok(venues.building(id,x));}
    @PostMapping("/admin/rooms") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> room(@Valid @RequestBody Venues.Room x){return ok(venues.room(null,x));}
    @PutMapping("/admin/rooms/{id}")
    ApiResponse<?> room(@PathVariable long id,@Valid @RequestBody Venues.Room x){return ok(venues.room(id,x));}
    @PostMapping("/admin/seats") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> seat(@Valid @RequestBody Venues.Seat x){return ok(venues.seat(null,x));}
    @PutMapping("/admin/seats/{id}")
    ApiResponse<?> seat(@PathVariable long id,@Valid @RequestBody Venues.Seat x){return ok(venues.seat(id,x));}
    @PutMapping("/admin/rooms/{id}/opening-rules")
    ApiResponse<?> rule(@PathVariable long id,@Valid @RequestBody Venues.Rule x){venues.rule(id,x);return ok(Map.of());}
}


