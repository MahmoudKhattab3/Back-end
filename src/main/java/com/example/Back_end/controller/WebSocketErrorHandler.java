package com.example.Back_end.controller;

import com.example.Back_end.dto.response.WsErrorResponse;
import com.example.Back_end.exception.BadRequestException;
import com.example.Back_end.exception.RateLimitedException;
import com.example.Back_end.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.web.bind.annotation.ControllerAdvice;

@ControllerAdvice
public class WebSocketErrorHandler {
    private static final Logger log = LoggerFactory.getLogger(WebSocketErrorHandler.class);

    @MessageExceptionHandler
    @SendToUser("/queue/errors")
    public WsErrorResponse handle(Exception exception) {
        if (exception instanceof RateLimitedException) {
            return new WsErrorResponse("RATE_LIMITED", "Request rate limit exceeded");
        }
        if (exception instanceof BadRequestException) {
            return new WsErrorResponse("INVALID_REQUEST", exception.getMessage());
        }
        if (exception instanceof ResourceNotFoundException) {
            return new WsErrorResponse("CHAT_NOT_FOUND", "Chat not found");
        }
        log.warn("websocket handler failed exception={}", exception.getClass().getSimpleName());
        return new WsErrorResponse("INTERNAL_ERROR", "The request could not be completed");
    }
}
