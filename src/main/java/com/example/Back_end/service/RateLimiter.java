package com.example.Back_end.service;

import java.util.UUID;

public interface RateLimiter {
    boolean allowSend(UUID userId);
    boolean allowTyping(UUID userId);
    boolean allowLogin(String remoteAddress);
}
