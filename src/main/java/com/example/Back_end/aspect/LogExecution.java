package com.example.Back_end.aspect;

import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface LogExecution {
    String level() default "DEBUG";
    boolean logArgs() default true;
    boolean logResult() default true;
}
