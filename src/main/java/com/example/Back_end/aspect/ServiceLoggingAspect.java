package com.example.Back_end.aspect;

import com.example.Back_end.util.LogSanitizer;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Aspect @Component @ConditionalOnProperty(name="app.logging.enabled", havingValue="true", matchIfMissing=true)
public class ServiceLoggingAspect {
    private static final Logger log=LoggerFactory.getLogger(ServiceLoggingAspect.class);
    @Value("${app.logging.slow-method-threshold-ms:500}") private long threshold;
    @Around("execution(* com.example.Back_end.service.impl..*(..)) && !@annotation(com.example.Back_end.aspect.NoLog) && !@within(com.example.Back_end.aspect.NoLog)")
    public Object log(ProceedingJoinPoint p) throws Throwable { long s=System.nanoTime(); Object result=p.proceed(); long ms=elapsed(s); if(log.isDebugEnabled()) log.debug("service method={} args={} durationMs={} result={}", p.getSignature().toShortString(), LogSanitizer.sanitize(p.getArgs()), ms, summarize(result)); if(ms>threshold) log.warn("Slow service method={} durationMs={} thresholdMs={}", p.getSignature().toShortString(), ms, threshold); return result; }
    private long elapsed(long s){return(System.nanoTime()-s)/1_000_000;} private String summarize(Object r){if(r==null)return"null";if(r instanceof java.util.Collection<?> c)return r.getClass().getSimpleName()+"[size="+c.size()+"]";return r.getClass().getSimpleName();}
}
