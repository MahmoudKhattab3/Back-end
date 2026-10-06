package com.example.Back_end.service;
import java.util.UUID;
public interface ChatAccessValidator { void assertParticipant(UUID chatId, UUID userId); }
