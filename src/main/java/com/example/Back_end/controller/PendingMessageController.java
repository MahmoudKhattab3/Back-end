package com.example.Back_end.controller;

import com.example.Back_end.dto.response.PendingMessageResponse;
import com.example.Back_end.service.CurrentUserService;
import com.example.Back_end.service.PendingMessageService;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/messages")
public class PendingMessageController {
    private final CurrentUserService currentUser;
    private final PendingMessageService pendingMessages;

    public PendingMessageController(CurrentUserService currentUser, PendingMessageService pendingMessages) {
        this.currentUser = currentUser;
        this.pendingMessages = pendingMessages;
    }

    @GetMapping("/pending")
    public List<PendingMessageResponse> pending(
            @RequestParam(required = false) UUID afterId,
            @RequestParam(defaultValue = "100") int limit) {
        return pendingMessages.loadPending(currentUser.getCurrentUser().getId(), afterId, limit);
    }
}
