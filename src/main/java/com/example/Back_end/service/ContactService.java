package com.example.Back_end.service;
import com.example.Back_end.dto.request.AddContactRequest;
import com.example.Back_end.dto.response.*;
import org.springframework.data.domain.*;
import java.util.UUID;
public interface ContactService { UserSummaryResponse search(String identifier); ContactResponse add(AddContactRequest request); Page<ContactResponse> list(String query, Pageable pageable); void delete(UUID id); }
