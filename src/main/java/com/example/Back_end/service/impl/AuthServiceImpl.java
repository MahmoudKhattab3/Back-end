package com.example.Back_end.service.impl;

import com.example.Back_end.dto.request.LoginRequest;
import com.example.Back_end.dto.request.LogoutRequest;
import com.example.Back_end.dto.request.RefreshTokenRequest;
import com.example.Back_end.dto.request.RegisterRequest;
import com.example.Back_end.dto.response.AuthResponse;
import com.example.Back_end.dto.response.UserResponse;
import com.example.Back_end.entity.Device;
import com.example.Back_end.entity.User;
import com.example.Back_end.entity.UserSession;
import com.example.Back_end.exception.DuplicateResourceException;
import com.example.Back_end.exception.InvalidCredentialsException;
import com.example.Back_end.exception.InvalidRefreshTokenException;
import com.example.Back_end.mapper.UserMapper;
import com.example.Back_end.repository.DeviceRepository;
import com.example.Back_end.repository.UserRepository;
import com.example.Back_end.repository.UserSessionRepository;
import com.example.Back_end.security.JwtService;
import com.example.Back_end.service.AuthService;
import com.example.Back_end.service.FileStorageService;
import com.example.Back_end.util.IdentifierNormalizer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthServiceImpl implements AuthService {
    private final UserRepository users;
    private final DeviceRepository devices;
    private final UserSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final FileStorageService files;
    private final UserMapper mapper;
    private final JwtService jwtService;
    private final long expirationMs;
    private final long refreshExpirationMs;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthServiceImpl(UserRepository users, DeviceRepository devices, UserSessionRepository sessions,
            PasswordEncoder passwordEncoder, FileStorageService files, UserMapper mapper, JwtService jwtService,
            @Value("${jwt.expiration-ms}") long expirationMs,
            @Value("${jwt.refresh-expiration-ms}") long refreshExpirationMs) {
        this.users = users;
        this.devices = devices;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.files = files;
        this.mapper = mapper;
        this.jwtService = jwtService;
        this.expirationMs = expirationMs;
        this.refreshExpirationMs = refreshExpirationMs;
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
    @Transactional
    public AuthResponse login(LoginRequest request) {
        String identifier = request.identifier();
        User user = (IdentifierNormalizer.isEmail(identifier)
                ? users.findByEmail(IdentifierNormalizer.email(identifier))
                : users.findByPhone(IdentifierNormalizer.phone(identifier)))
                .orElseThrow(InvalidCredentialsException::new);
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash()))
            throw new InvalidCredentialsException();
        Device device = resolveDevice(user, request);
        user.setLastSeenAt(OffsetDateTime.now(ZoneOffset.UTC));
        String refreshToken = generateRefreshToken();
        UserSession session = createSession(user, device, refreshToken);
        sessions.save(session);
        return response(user, device, refreshToken);
    }

    @Override
    @Transactional
    public AuthResponse refresh(RefreshTokenRequest request) {
        UserSession oldSession = sessions.findByRefreshTokenHash(hash(request.refreshToken()))
                .orElseThrow(InvalidRefreshTokenException::new);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (oldSession.getRevokedAt() != null || !oldSession.getExpiresAt().isAfter(now))
            throw new InvalidRefreshTokenException();

        oldSession.setRevokedAt(now);
        String refreshToken = generateRefreshToken();
        UserSession newSession = createSession(oldSession.getUser(), oldSession.getDevice(), refreshToken);
        sessions.save(newSession);
        return response(oldSession.getUser(), oldSession.getDevice(), refreshToken);
    }

    @Override
    @Transactional
    public void logout(LogoutRequest request) {
        sessions.findByRefreshTokenHash(hash(request.refreshToken())).ifPresent(session -> {
            if (session.getRevokedAt() == null) session.setRevokedAt(OffsetDateTime.now(ZoneOffset.UTC));
        });
    }

    private Device resolveDevice(User user, LoginRequest request) {
        Device device = request.deviceId() == null
                ? new Device()
                : devices.findByIdAndUserId(request.deviceId(), user.getId()).orElseThrow(InvalidCredentialsException::new);
        device.setUser(user);
        if (hasText(request.deviceName())) device.setDeviceName(request.deviceName().trim());
        if (hasText(request.platform())) device.setPlatform(request.platform().trim());
        if (hasText(request.pushToken())) device.setPushToken(request.pushToken().trim());
        device.setLastActiveAt(OffsetDateTime.now(ZoneOffset.UTC));
        return devices.save(device);
    }

    private UserSession createSession(User user, Device device, String refreshToken) {
        UserSession session = new UserSession();
        session.setUser(user);
        session.setDevice(device);
        session.setRefreshTokenHash(hash(refreshToken));
        session.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(refreshExpirationMs / 1000));
        return session;
    }

    private AuthResponse response(User user, Device device, String refreshToken) {
        return new AuthResponse(jwtService.generateToken(user), refreshToken, "Bearer", expirationMs / 1000,
                refreshExpirationMs / 1000, device.getId(), mapper.toResponse(user));
    }

    private String generateRefreshToken() {
        byte[] bytes = new byte[64];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String token) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
