package com.example.Back_end.aspect;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Aspect @Component @ConditionalOnProperty(name="app.logging.enabled", havingValue="true", matchIfMissing=true)
public class RepositoryLoggingAspect {
    private static final Logger log=LoggerFactory.getLogger(RepositoryLoggingAspect.class);
    @Value("${app.logging.slow-query-threshold-ms:300}") private long threshold;
    @Around("execution(* com.example.Back_end.repository..*(..)) && !@annotation(com.example.Back_end.aspect.NoLog) && !@within(com.example.Back_end.aspect.NoLog)")
    public Object log(ProceedingJoinPoint p) throws Throwable { long s=System.nanoTime(); try { Object r=p.proceed(); long ms=(System.nanoTime()-s)/1_000_000; if(log.isTraceEnabled()) log.trace("repository method={} durationMs={}",p.getSignature().toShortString(),ms); if(ms>threshold)log.warn("Slow repository query={} durationMs={} thresholdMs={}",p.getSignature().toShortString(),ms,threshold); return r;}catch(Throwable e){throw e;} }
}
