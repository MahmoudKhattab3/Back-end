package com.example.Back_end.dto.response;

import java.time.OffsetDateTime;

public record ErrorResponse(OffsetDateTime timestamp, int status, Object message, String path) {
}
