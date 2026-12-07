package com.example.Back_end.dto.request;

import java.util.List;
import java.util.UUID;

public record DeliveredAckRequest(List<UUID> messageIds) {
}
