package com.example.Back_end.aspect;

import com.example.Back_end.util.LogSanitizer;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.*;

@Aspect @Component @ConditionalOnProperty(name="app.logging.enabled", havingValue="true", matchIfMissing=true)
public class ControllerLoggingAspect {
    private static final Logger log = LoggerFactory.getLogger(ControllerLoggingAspect.class);
    @Around("execution(* com.example.Back_end.controller..*(..)) && !@annotation(com.example.Back_end.aspect.NoLog) && !@within(com.example.Back_end.aspect.NoLog)")
    public Object log(ProceedingJoinPoint p) throws Throwable {
        HttpServletRequest r = request(); long start=System.nanoTime(); String user=org.slf4j.MDC.get("userId");
        if (log.isDebugEnabled()) log.debug("HTTP {} {} controller={}#{} user={} ip={} args={}", r==null?"-":r.getMethod(), r==null?"-":r.getRequestURI(), p.getSignature().getDeclaringType().getSimpleName(), p.getSignature().getName(), user==null?"anonymous":user, r==null?"-":r.getRemoteAddr(), LogSanitizer.sanitize(p.getArgs()));
        try { Object result=p.proceed(); log.info("HTTP controller={}#{} outcome=success durationMs={}", p.getSignature().getDeclaringType().getSimpleName(), p.getSignature().getName(), elapsed(start)); return result; }
        catch(Throwable ex) { log.warn("HTTP controller={}#{} outcome=error exception={} durationMs={}", p.getSignature().getDeclaringType().getSimpleName(), p.getSignature().getName(), ex.getClass().getSimpleName(), elapsed(start)); throw ex; }
    }
    private HttpServletRequest request() { var a=RequestContextHolder.getRequestAttributes(); return a instanceof ServletRequestAttributes s ? s.getRequest() : null; }
    private long elapsed(long s) { return (System.nanoTime()-s)/1_000_000; }
}
