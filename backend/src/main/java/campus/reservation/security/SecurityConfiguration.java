package campus.reservation.security;

import campus.reservation.contract.Actor;
import campus.reservation.contract.Role;
import campus.reservation.web.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import org.springframework.security.web.*;
import org.springframework.security.web.access.AccessDeniedHandler;

@Configuration
public class SecurityConfiguration {
    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, ObjectMapper json, JdbcTemplate db) throws Exception {
        AuthenticationEntryPoint unauthorized = (req,res,err) -> write(json,req,res,401,"UNAUTHENTICATED","请先登录");
        AccessDeniedHandler forbidden = (req,res,err) -> write(json,req,res,403,"FORBIDDEN","无权执行此操作");
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/reservations/**","/api/v1/violations/**").hasRole("STUDENT")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(s -> s.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden)
                        .jwt(j -> j.jwtAuthenticationConverter(token -> {
                            long userId;
                            try { userId = Long.parseLong(token.getSubject()); }
                            catch (NumberFormatException ex) { throw new InvalidBearerTokenException("Invalid subject"); }
                            var roles = db.queryForList("SELECT role FROM user_account WHERE id=? AND status='ACTIVE'",String.class,userId);
                            if (roles.isEmpty()) throw new InvalidBearerTokenException("Account unavailable");
                            var actor = new Actor(userId, Role.valueOf(roles.get(0)));
                            return new UsernamePasswordAuthenticationToken(actor, null, List.of(new SimpleGrantedAuthority("ROLE_"+actor.role())));
                        })))
                .exceptionHandling(e -> e.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .build();
    }

    private void write(ObjectMapper json, HttpServletRequest req, HttpServletResponse res,
                       int status, String code, String message) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(res.getOutputStream(), new ApiResponse<>(code, message, null, TraceFilter.id(req)));
    }
}

