package com.example.Back_end.controller;

import com.example.Back_end.dto.request.DirectChatRequest;
import com.example.Back_end.dto.response.*;
import com.example.Back_end.service.ChatService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/chats")
public class ChatController {
    private final ChatService service;

    public ChatController(ChatService service) {
        this.service = service;
    }

    @GetMapping
    public Page<ChatSummaryResponse> list(@PageableDefault(size = 20) Pageable pageable) {
        return service.list(pageable);
    }

    @PostMapping("/direct")
    public ChatSummaryResponse direct(@Valid @RequestBody DirectChatRequest request) {
        return service.direct(request);
    }

    @GetMapping(value = "/{chatId}/messages", params = { "!beforeId", "!limit" })
    public Page<MessageResponse> messages(@PathVariable UUID chatId,
            @PageableDefault(size = 30, sort = "sentAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.messages(chatId, pageable);
    }

    @GetMapping(value = "/{chatId}/messages", params = "beforeId")
    public java.util.List<MessageResponse> messagesBefore(
            @PathVariable UUID chatId,
            @RequestParam UUID beforeId,
            @RequestParam(defaultValue = "30") int limit) {
        return service.messagesBefore(chatId, beforeId, limit);
    }

    @GetMapping(value = "/{chatId}/messages", params = { "limit", "!beforeId" })
    public java.util.List<MessageResponse> latestMessages(
            @PathVariable UUID chatId,
            @RequestParam(defaultValue = "30") int limit) {
        return service.messagesBefore(chatId, null, limit);
    }
}
