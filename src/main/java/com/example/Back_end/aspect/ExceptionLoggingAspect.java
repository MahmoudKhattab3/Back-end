package com.example.Back_end.aspect;

import com.example.Back_end.exception.*;
import org.aspectj.lang.annotation.*;
import org.slf4j.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Aspect @Component @ConditionalOnProperty(name="app.logging.enabled", havingValue="true", matchIfMissing=true)
public class ExceptionLoggingAspect {
    private static final Logger log=LoggerFactory.getLogger(ExceptionLoggingAspect.class);
    @AfterThrowing(pointcut="execution(* com.example.Back_end..*(..)) && !within(com.example.Back_end.aspect..*) && !@within(com.example.Back_end.aspect.NoLog) && !@annotation(com.example.Back_end.aspect.NoLog)", throwing="ex")
    public void log(Throwable ex) { if (ex instanceof ResourceNotFoundException || ex instanceof DuplicateResourceException || ex instanceof BadRequestException || ex instanceof InvalidCredentialsException || ex instanceof InvalidRefreshTokenException || ex instanceof InvalidFileException || ex instanceof IllegalArgumentException) log.warn("Business exception type={} message={}",ex.getClass().getSimpleName(),ex.getMessage()); else log.error("Unexpected exception type={}",ex.getClass().getSimpleName(),ex); }
}
