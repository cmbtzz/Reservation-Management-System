package campus.reservation.identity;

import campus.reservation.web.*;
import campus.reservation.contract.IdentityPort;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class IdentityController {
    public record Register(@NotBlank @Size(max=64) String account, @NotBlank @Size(min=8,max=72) String password, @NotBlank @Size(max=80) String name) {}
    public record Login(@NotBlank @Size(max=64) String account,@NotBlank @Size(max=72) String password) {}
    public record Contact(@NotNull @Size(max=128) String contact) {}
    private final Accounts accounts;
    private final IdentityPort identity;
    private final AuditQuery auditQuery;
    public IdentityController(Accounts accounts, IdentityPort identity, AuditQuery auditQuery) {
        this.accounts=accounts;
        this.identity=identity;
        this.auditQuery=auditQuery;
    }

    @GetMapping("/admin/audit-logs")
    ApiResponse<?> audit(@RequestParam(required=false) String targetType,@RequestParam(required=false) Long targetId,
                          @RequestParam(required=false) Long operatorId,@RequestParam(defaultValue="1") int page,
                          HttpServletRequest req) {
        return ApiResponse.success(auditQuery.auditLog(targetType,targetId,operatorId,page),TraceFilter.id(req));
    }

    @PostMapping("/auth/register") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> register(@Valid @RequestBody Register data,HttpServletRequest req) {
        return ApiResponse.success(Map.of("id",accounts.register(data.account(),data.password(),data.name())),TraceFilter.id(req));
    }
    @PostMapping("/auth/login")
    ApiResponse<?> login(@Valid @RequestBody Login data,HttpServletRequest req) {
        return ApiResponse.success(accounts.login(data.account(),data.password()),TraceFilter.id(req));
    }
    @GetMapping("/me")
    ApiResponse<?> me(HttpServletRequest req) {
        return ApiResponse.success(accounts.profile(identity.currentActor().userId()),TraceFilter.id(req));
    }
    @PatchMapping("/me")
    ApiResponse<?> update(@Valid @RequestBody Contact data,HttpServletRequest req) {
        accounts.updateContact(identity.currentActor().userId(),data.contact());
        return ApiResponse.success(data,TraceFilter.id(req));
    }
}
