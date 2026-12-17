package campus.reservation.identity;

import campus.reservation.contract.*;
import campus.reservation.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;

@Service
class AuditQuery {
    private final JdbcTemplate db;
    private final IdentityPort identity;
    AuditQuery(JdbcTemplate db,IdentityPort identity) {
        this.db=db;
        this.identity=identity;
    }

    public List<Map<String,Object>> auditLog(String targetType,Long targetId,Long operatorId,int page) {
        if(identity.currentActor().role()!=Role.ADMIN)
            throw new BusinessException(HttpStatus.FORBIDDEN,"FORBIDDEN","无权查看审计日志");
        if(page<1 || (targetType!=null && (targetType.isBlank() || targetType.length()>40)))
            throw new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_INPUT","请检查页码和对象类型");
        return db.queryForList("""
            SELECT id,operator_id AS operatorId,action,target_type AS targetType,target_id AS targetId,
                   result,reason,trace_id AS traceId,CONCAT(REPLACE(created_at,' ','T'),'+08:00') AS createdAt
            FROM audit_log WHERE (? IS NULL OR target_type=?) AND (? IS NULL OR target_id=?)
            AND (? IS NULL OR operator_id=?) ORDER BY created_at DESC,id DESC LIMIT 50 OFFSET ?
            """,targetType,targetType,targetId,targetId,operatorId,operatorId,50L*(page-1));
    }
}
