package com.example.Back_end.exception;

public class RateLimitedException extends RuntimeException {
    public RateLimitedException() {
        super("Too many requests. Try again shortly.");
    }
}
