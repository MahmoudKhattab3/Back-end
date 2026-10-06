package com.example.Back_end.dto.request;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record AddContactRequest(@NotBlank String identifier, @Size(max = 50) String nickname) { }
