package com.example.Back_end.service.impl;
import com.example.Back_end.exception.ResourceNotFoundException;
import com.example.Back_end.repository.ConversationMemberRepository;
import com.example.Back_end.service.ChatAccessValidator;
import java.util.UUID;
import org.springframework.stereotype.Service;
@Service public class ChatAccessValidatorImpl implements ChatAccessValidator { private final ConversationMemberRepository members; public ChatAccessValidatorImpl(ConversationMemberRepository m){members=m;} public void assertParticipant(UUID chatId,UUID userId){if(!members.existsByConversationIdAndUserId(chatId,userId))throw new ResourceNotFoundException("Chat not found");} }
