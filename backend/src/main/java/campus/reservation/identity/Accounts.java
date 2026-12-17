package campus.reservation.identity;

import campus.reservation.contract.Role;
import campus.reservation.contract.EligibilityPort;
import campus.reservation.web.BusinessException;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Accounts {
    public record Session(String token, Role role, OffsetDateTime expiresAt) {}
    public record Profile(long id, String account, Role role, String name, String contact, boolean canReserve) {}
    private record Credential(long id, String hash, Role role, String status, int failures, LocalDateTime lockedUntil) {}
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final Clock clock;
    private final String dummyHash;
    private final EligibilityPort eligibility;

    public Accounts(JdbcTemplate db, BCryptPasswordEncoder passwords, JwtEncoder tokens, Clock clock, EligibilityPort eligibility) {
        this.eligibility=eligibility;
        this.db=db; this.passwords=passwords; this.tokens=tokens; this.clock=clock;
        this.dummyHash=passwords.encode(java.util.UUID.randomUUID().toString());
    }

    public long register(String account, String password, String name) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_PASSWORD","密码最多 72 字节");
        var key = new GeneratedKeyHolder();
        String hash=passwords.encode(password);
        try {
            db.update(c -> {
                var ps=c.prepareStatement("INSERT INTO user_account(account,password_hash,name,role) VALUES (?,?,?,'STUDENT')", Statement.RETURN_GENERATED_KEYS);
                ps.setString(1,account.strip()); ps.setString(2,hash); ps.setString(3,name.strip());
                return ps;
            },key);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(HttpStatus.CONFLICT,"ACCOUNT_TAKEN","账号已被注册");
        }
        return key.getKey().longValue();
    }

    // Wrong-password counters must commit even though the HTTP request is rejected.
    @Transactional(noRollbackFor=BusinessException.class)
    public Session login(String account, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) throw invalid();
        var rows=db.query("SELECT id,password_hash,role,status,failed_attempts,locked_until FROM user_account WHERE account=? FOR UPDATE",
            (rs,n)->new Credential(rs.getLong(1),rs.getString(2),Role.valueOf(rs.getString(3)),rs.getString(4),rs.getInt(5),rs.getObject(6,LocalDateTime.class)),account.strip());
        var now=LocalDateTime.now(clock);
        if (rows.isEmpty()) {
            passwords.matches(password,dummyHash);
            throw invalid();
        }
        var user=rows.get(0);
        if (user.lockedUntil()!=null && now.isBefore(user.lockedUntil())) throw invalid();
        if (!passwords.matches(password,user.hash())) {
            int failures=(user.lockedUntil()==null?user.failures():0)+1;
            db.update("UPDATE user_account SET failed_attempts=?,locked_until=? WHERE id=?",failures,
                failures>=5?now.plusMinutes(10):null,user.id());
            throw invalid();
        }
        if (!user.status().equals("ACTIVE")) throw new BusinessException(HttpStatus.FORBIDDEN,"ACCOUNT_DISABLED","账号已停用，请联系管理员");
        db.update("UPDATE user_account SET failed_attempts=0,locked_until=NULL WHERE id=?",user.id());
        Instant issued=clock.instant(), expiry=issued.plusSeconds(3600);
        var claims=JwtClaimsSet.builder().issuer("reservation-api").subject(Long.toString(user.id())).issuedAt(issued).expiresAt(expiry).build();
        String token=tokens.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new Session(token,user.role(),expiry.atZone(clock.getZone()).toOffsetDateTime());
    }

    private BusinessException invalid() {
        return new BusinessException(HttpStatus.UNAUTHORIZED,"INVALID_CREDENTIALS","账号或密码无效，连续失败后请在 10 分钟后重试");
    }

    public Profile profile(long id) {
        boolean eligible=eligibility.canReserve(id);
        return db.queryForObject("SELECT id,account,role,name,contact FROM user_account WHERE id=?",
            (rs,n)->new Profile(rs.getLong(1),rs.getString(2),Role.valueOf(rs.getString(3)),rs.getString(4),rs.getString(5),eligible && "STUDENT".equals(rs.getString(3))),id);
    }

    public void updateContact(long id,String contact) {
        db.update("UPDATE user_account SET contact=? WHERE id=?",contact,id);
    }
}
