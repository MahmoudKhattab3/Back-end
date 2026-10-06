package com.example.Back_end.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.example.Back_end.dto.request.LoginRequest;
import com.example.Back_end.dto.request.RegisterRequest;
import com.example.Back_end.dto.response.UserResponse;
import com.example.Back_end.entity.User;
import com.example.Back_end.exception.DuplicateResourceException;
import com.example.Back_end.exception.InvalidCredentialsException;
import com.example.Back_end.mapper.UserMapper;
import com.example.Back_end.repository.UserRepository;
import com.example.Back_end.repository.DeviceRepository;
import com.example.Back_end.repository.UserSessionRepository;
import com.example.Back_end.entity.UserSession;
import com.example.Back_end.security.JwtService;
import com.example.Back_end.service.FileStorageService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {
    @Mock
    UserRepository users;
    @Mock
    DeviceRepository devices;
    @Mock
    UserSessionRepository sessions;
    @Mock
    FileStorageService files;
    @Mock
    UserMapper mapper;
    @Mock
    JwtService jwt;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder();
    private AuthServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AuthServiceImpl(users, devices, sessions, encoder, files, mapper, jwt, 86_400_000L, 2_592_000_000L);
    }

    private RegisterRequest registration() {
        RegisterRequest r = new RegisterRequest();
        r.setName("Alice Smith");
        r.setEmail(" Alice@Example.COM ");
        r.setPhone("+20 123-456-7890");
        r.setPassword("password1");
        return r;
    }

    @Test
    void successfulRegister() {
        RegisterRequest request = registration();
        when(users.findByEmail("alice@example.com")).thenReturn(Optional.empty());
        when(users.findByPhone("+201234567890")).thenReturn(Optional.empty());
        when(users.saveAndFlush(any(User.class))).thenAnswer(i -> i.getArgument(0));
        when(mapper.toResponse(any())).thenReturn(mock(UserResponse.class));
        service.register(request);
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(captor.capture());
        assertEquals("alice@example.com", captor.getValue().getEmail());
        assertEquals("+201234567890", captor.getValue().getPhone());
        assertTrue(encoder.matches("password1", captor.getValue().getPasswordHash()));
    }

    @Test
    void duplicateEmail() {
        when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(mock(User.class)));
        assertThrows(DuplicateResourceException.class, () -> service.register(registration()));
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void duplicatePhone() {
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());
        when(users.findByPhone("+201234567890")).thenReturn(Optional.of(mock(User.class)));
        assertThrows(DuplicateResourceException.class, () -> service.register(registration()));
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void registerWithoutPhoto() {
        when(users.findByEmail(anyString())).thenReturn(Optional.empty());
        when(users.findByPhone(anyString())).thenReturn(Optional.empty());
        when(users.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(mapper.toResponse(any())).thenReturn(mock(UserResponse.class));
        service.register(registration());
        verify(files).storeProfileImage(null);
        verify(files, never()).delete(any());
    }

    @Test
    void loginSuccess() {
        User user = mock(User.class);
        when(user.getPasswordHash()).thenReturn(encoder.encode("password1"));
        when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(jwt.generateToken(user)).thenReturn("token");
        when(mapper.toResponse(user)).thenReturn(mock(UserResponse.class));
        when(devices.save(any())).thenAnswer(i -> i.getArgument(0));
        assertEquals("token", service.login(new LoginRequest(" Alice@Example.Com ", "password1")).accessToken());
        ArgumentCaptor<UserSession> sessionCaptor = ArgumentCaptor.forClass(UserSession.class);
        verify(sessions).save(sessionCaptor.capture());
        assertNotNull(sessionCaptor.getValue().getRefreshTokenHash());
        assertNotEquals("token", sessionCaptor.getValue().getRefreshTokenHash());
    }

    @Test
    void loginWrongPassword() {
        User user = mock(User.class);
        when(user.getPasswordHash()).thenReturn(encoder.encode("password1"));
        when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        assertThrows(InvalidCredentialsException.class,
                () -> service.login(new LoginRequest("alice@example.com", "wrong")));
    }
}
