package campus.reservation.fulfillment;

import campus.reservation.web.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1")
class OperationsController {
    private final Violations violations;
    private final Statistics statistics;
    OperationsController(Violations violations,Statistics statistics) { this.violations=violations; this.statistics=statistics; }
    record Appeal(String text) {}
    record Review(String decision,String reason) {}
    @GetMapping("/violations/mine")
    ApiResponse<?> mine(HttpServletRequest req) { return ApiResponse.success(violations.list(false),TraceFilter.id(req)); }
    @GetMapping("/admin/violations")
    ApiResponse<?> list(HttpServletRequest req) { return ApiResponse.success(violations.list(true),TraceFilter.id(req)); }
    @GetMapping("/violations/{id}/events")
    ApiResponse<?> events(@PathVariable long id,HttpServletRequest req) {
        return ApiResponse.success(violations.events(id,false),TraceFilter.id(req));
    }
    @GetMapping("/admin/violations/{id}/events")
    ApiResponse<?> adminEvents(@PathVariable long id,HttpServletRequest req) {
        return ApiResponse.success(violations.events(id,true),TraceFilter.id(req));
    }
    @PostMapping("/violations/{id}/appeal")
    ApiResponse<?> appeal(@PathVariable long id,@RequestBody Appeal input,HttpServletRequest req) {
        return ApiResponse.success(violations.act(id,false,"APPEAL",input.text()),TraceFilter.id(req));
    }
    @PostMapping("/admin/violations/{id}/review")
    ApiResponse<?> review(@PathVariable long id,@RequestBody Review input,HttpServletRequest req) {
        return ApiResponse.success(violations.act(id,true,input.decision(),input.reason()),TraceFilter.id(req));
    }
    @GetMapping("/admin/overview")
    ApiResponse<?> overview(HttpServletRequest req) {
        return ApiResponse.success(statistics.overview(),TraceFilter.id(req));
    }
    @GetMapping("/admin/statistics")
    ApiResponse<?> stats(@RequestParam(required=false) Long roomId,@RequestParam LocalDate fromDate,@RequestParam LocalDate toDate,HttpServletRequest req) {
        return ApiResponse.success(statistics.summarize(roomId,fromDate,toDate),TraceFilter.id(req));
    }
    @GetMapping(value="/admin/statistics.csv",produces="text/csv;charset=UTF-8")
    ResponseEntity<String> csv(@RequestParam(required=false) Long roomId,@RequestParam LocalDate fromDate,@RequestParam LocalDate toDate) {
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=statistics.csv").body(statistics.summarize(roomId,fromDate,toDate).csv());
    }
}
