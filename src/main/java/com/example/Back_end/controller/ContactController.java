package com.example.Back_end.controller;

import com.example.Back_end.dto.request.AddContactRequest;
import com.example.Back_end.dto.response.*;
import com.example.Back_end.service.ContactService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/contacts")
public class ContactController {
    private final ContactService service;

    public ContactController(ContactService service) {
        this.service = service;
    }

    @GetMapping("/search")
    public UserSummaryResponse search(@RequestParam String identifier) {
        return service.search(identifier);
    }

    @PostMapping
    public ResponseEntity<ContactResponse> add(@Valid @RequestBody AddContactRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(request));
    }

    @GetMapping
    public Page<ContactResponse> list(@RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "contactUser.name") Pageable pageable) {
        return service.list(q, pageable);
    }

    @DeleteMapping("/{contactId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID contactId) {
        service.delete(contactId);
    }
}
