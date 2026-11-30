package com.example.Back_end.aspect;

import com.example.Back_end.util.LogSanitizer;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Aspect @Component @ConditionalOnProperty(name="app.logging.enabled", havingValue="true", matchIfMissing=true)
public class AnnotationLoggingAspect {
    private static final Logger log=LoggerFactory.getLogger(AnnotationLoggingAspect.class);
    @Around("@annotation(annotation)")
    public Object log(ProceedingJoinPoint p, LogExecution annotation) throws Throwable {
        long start=System.nanoTime(); if(annotation.logArgs() && log.isDebugEnabled()) log.debug("execution method={} args={}",p.getSignature().toShortString(),LogSanitizer.sanitize(p.getArgs()));
        Object result=p.proceed(); long ms=(System.nanoTime()-start)/1_000_000;
        if(annotation.logResult() && log.isDebugEnabled()) log.debug("execution method={} durationMs={} result={}",p.getSignature().toShortString(),ms,LogSanitizer.sanitize(result)); return result;
    }
}
