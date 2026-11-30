package com.example.Back_end.service.impl;

import com.example.Back_end.dto.request.AddContactRequest;
import com.example.Back_end.dto.response.*;
import com.example.Back_end.entity.*;
import com.example.Back_end.exception.*;
import com.example.Back_end.mapper.ContactMapper;
import com.example.Back_end.repository.*;
import com.example.Back_end.service.*;
import com.example.Back_end.util.IdentifierNormalizer;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
public class ContactServiceImpl implements ContactService {
    private final ContactRepository contacts;
    private final UserRepository users;
    private final CurrentUserService current;
    private final ContactMapper mapper;

    public ContactServiceImpl(ContactRepository c, UserRepository u, CurrentUserService cu, ContactMapper m) {
        contacts = c;
        users = u;
        current = cu;
        mapper = m;
    }

    @Transactional(readOnly = true)
    public UserSummaryResponse search(String identifier) {
        User owner = current.getCurrentUser(), found = find(identifier);
        self(owner, found);
        return mapper.toUserSummary(found, contacts.existsByOwnerIdAndContactUserId(owner.getId(), found.getId()));
    }

    @Transactional
    public ContactResponse add(AddContactRequest r) {
        User owner = current.getCurrentUser(), found = find(r.identifier());
        self(owner, found);
        if (contacts.existsByOwnerIdAndContactUserId(owner.getId(), found.getId()))
            throw new DuplicateResourceException("User is already in your contacts");
        Contact c = new Contact();
        c.setOwner(owner);
        c.setContactUser(found);
        c.setNickname(r.nickname() == null || r.nickname().isBlank() ? null : r.nickname().trim());
        try {
            return mapper.toResponse(contacts.saveAndFlush(c));
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateResourceException("User is already in your contacts");
        }
    }

    @Transactional(readOnly = true)
    public Page<ContactResponse> list(String q, Pageable p) {
        UUID id = current.getCurrentUser().getId();
        return (q == null || q.isBlank() ? contacts.findByOwnerId(id, p)
                : contacts.findByOwnerIdAndContactUserNameContainingIgnoreCaseOrOwnerIdAndNicknameContainingIgnoreCase(
                        id, q.trim(), id, q.trim(), p))
                .map(mapper::toResponse);
    }

    @Transactional
    public void delete(UUID id) {
        contacts.delete(contacts.findByIdAndOwnerId(id, current.getCurrentUser().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Contact not found")));
    }

    private User find(String x) {
        boolean email = IdentifierNormalizer.isEmail(x);
        return (email ? users.findByEmail(IdentifierNormalizer.email(x))
                : users.findByPhone(IdentifierNormalizer.phone(x)))
                .orElseThrow(() -> new ResourceNotFoundException("No user found with this email or phone"));
    }

    private void self(User a, User b) {
        if (a.getId().equals(b.getId()))
            throw new BadRequestException("You cannot add yourself");
    }
}
