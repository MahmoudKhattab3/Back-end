package com.example.Back_end.security;
import com.example.Back_end.aspect.NoLog;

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
@NoLog
public class RequestCorrelationFilter extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String id=request.getHeader("X-Request-Id"); if(id==null||id.isBlank()) id=UUID.randomUUID().toString();
        MDC.put("requestId", id); response.setHeader("X-Request-Id", id);
        try { chain.doFilter(request,response); } finally { MDC.remove("userId"); MDC.remove("requestId"); }
    }
}
