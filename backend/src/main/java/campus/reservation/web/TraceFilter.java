package campus.reservation.web;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceFilter extends OncePerRequestFilter {
    public static String id(HttpServletRequest request) {
        return (String) request.getAttribute("traceId");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        String id = UUID.randomUUID().toString();
        req.setAttribute("traceId", id);
        res.setHeader("X-Trace-Id", id);
        try (MDC.MDCCloseable ignored = MDC.putCloseable("traceId", id)) {
            chain.doFilter(req, res);
        }
    }
}
