package com.example.Back_end.service;

import com.example.Back_end.dto.request.SendMessageRequest;
import com.example.Back_end.dto.response.ServerAckResponse;
import java.util.UUID;

public interface MessageService {
    ServerAckResponse send(UUID senderId, SendMessageRequest request);

    ServerAckResponse findDuplicate(UUID senderId, SendMessageRequest request);
}
