package campus.reservation.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
public class HealthController {
    private final JdbcTemplate database;

    public HealthController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping("/api/v1/health")
    ApiResponse<Map<String,String>> health(HttpServletRequest request) {
        database.queryForObject("SELECT 1", Integer.class);
        return ApiResponse.success(Map.of("status", "UP"), TraceFilter.id(request));
    }
}
