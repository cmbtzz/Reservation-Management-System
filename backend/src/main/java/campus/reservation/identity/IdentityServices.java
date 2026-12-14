package campus.reservation.identity;

import campus.reservation.contract.*;
import campus.reservation.web.BusinessException;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class IdentityServices implements IdentityPort, AuditPort {
    private final JdbcTemplate db;
    public IdentityServices(JdbcTemplate db) { this.db = db; }

    public Actor currentActor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Actor actor))
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "请先登录");
        return actor;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Actor actor, String action, String targetType, long targetId, String reason) {
        db.update("INSERT INTO audit_log(operator_id,action,target_type,target_id,result,reason,trace_id) VALUES (?,?,?,?, 'SUCCESS',?,?)",
                actor == null ? null : actor.userId(), action, targetType, targetId, reason, MDC.get("traceId"));
    }
}
