package com.example.Back_end.service.impl;

import com.example.Back_end.dto.request.LoginRequest;
import com.example.Back_end.dto.request.RegisterRequest;
import com.example.Back_end.dto.response.AuthResponse;
import com.example.Back_end.dto.response.UserResponse;
import com.example.Back_end.entity.User;
import com.example.Back_end.exception.DuplicateResourceException;
import com.example.Back_end.exception.InvalidCredentialsException;
import com.example.Back_end.mapper.UserMapper;
import com.example.Back_end.repository.UserRepository;
import com.example.Back_end.security.JwtService;
import com.example.Back_end.service.AuthService;
import com.example.Back_end.service.FileStorageService;
import com.example.Back_end.util.IdentifierNormalizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthServiceImpl implements AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final FileStorageService files;
    private final UserMapper mapper;
    private final JwtService jwtService;
    private final long expirationMs;

    public AuthServiceImpl(UserRepository users, PasswordEncoder passwordEncoder, FileStorageService files,
            UserMapper mapper, JwtService jwtService, @Value("${jwt.expiration-ms}") long expirationMs) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.files = files;
        this.mapper = mapper;
        this.jwtService = jwtService;
        this.expirationMs = expirationMs;
    }

    @Override
    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = IdentifierNormalizer.email(request.getEmail());
        String phone = IdentifierNormalizer.phone(request.getPhone());
        if (users.findByEmail(email).isPresent())
            throw new DuplicateResourceException("Email is already in use");
        if (users.findByPhone(phone).isPresent())
            throw new DuplicateResourceException("Phone is already in use");
        String savedFile = files.storeProfileImage(request.getPhoto());
        try {
            User user = new User();
            user.setName(request.getName().trim());
            user.setEmail(email);
            user.setPhone(phone);
            user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
            user.setProfilePhoto(savedFile);
            return mapper.toResponse(users.saveAndFlush(user));
        } catch (DataIntegrityViolationException ex) {
            files.delete(savedFile);
            throw new DuplicateResourceException("Email or phone is already in use");
        } catch (RuntimeException ex) {
            files.delete(savedFile);
            throw ex;
        }
    }

    @Override
    public AuthResponse login(LoginRequest request) {
        String identifier = request.identifier();
        User user = (IdentifierNormalizer.isEmail(identifier)
                ? users.findByEmail(IdentifierNormalizer.email(identifier))
                : users.findByPhone(IdentifierNormalizer.phone(identifier)))
                .orElseThrow(InvalidCredentialsException::new);
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash()))
            throw new InvalidCredentialsException();
        return new AuthResponse(jwtService.generateToken(user), "Bearer", expirationMs / 1000, mapper.toResponse(user));
    }
}
