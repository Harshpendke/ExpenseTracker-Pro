package com.harsh.expensetracker.service.impl;

import com.harsh.expensetracker.dto.LoginRequest;
import com.harsh.expensetracker.dto.LoginResponse;
import com.harsh.expensetracker.dto.UserRegistrationRequest;
import com.harsh.expensetracker.dto.UserResponse;
import com.harsh.expensetracker.entity.Role;
import com.harsh.expensetracker.entity.User;
import com.harsh.expensetracker.exception.InvalidCredentialsException;
import com.harsh.expensetracker.exception.UserAlreadyExistsException;
import com.harsh.expensetracker.repository.UserRepository;
import com.harsh.expensetracker.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtService jwtService;

    @Mock
    private PasswordEncoder passwordEncoder;

    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        userService = new UserServiceImpl(userRepository, jwtService, passwordEncoder);
    }

    @Test
    void registersNewUserWithEncodedPassword() {
        UserRegistrationRequest request = new UserRegistrationRequest();
        request.setFullName("Alice");
        request.setEmail("alice@example.com");
        request.setPassword("secret123");

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("encoded-secret");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(1L);
            u.setRole(Role.USER);
            return u;
        });

        UserResponse response = userService.registerUser(request);

        assertEquals(1L, response.getId());
        assertEquals("Alice", response.getFullName());
        assertEquals("alice@example.com", response.getEmail());
        verify(passwordEncoder).encode("secret123");
    }

    @Test
    void rejectsDuplicateRegistrationEmail() {
        UserRegistrationRequest request = new UserRegistrationRequest();
        request.setFullName("Alice");
        request.setEmail("alice@example.com");
        request.setPassword("secret123");

        when(userRepository.findByEmail("alice@example.com"))
                .thenReturn(Optional.of(User.builder().id(1L).build()));

        assertThrows(UserAlreadyExistsException.class, () -> userService.registerUser(request));
        verify(userRepository, never()).save(any());
    }

    @Test
    void logsInValidUserAndIssuesJwtToken() {
        User user = User.builder()
                .id(1L)
                .fullName("Alice")
                .email("alice@example.com")
                .password("encoded")
                .role(Role.USER)
                .build();

        LoginRequest request = new LoginRequest();
        request.setEmail("alice@example.com");
        request.setPassword("secret123");

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret123", "encoded")).thenReturn(true);
        when(jwtService.generateToken("alice@example.com")).thenReturn("jwt-token");

        LoginResponse response = userService.loginUser(request);

        assertEquals("jwt-token", response.getToken());
        assertEquals(1L, response.getUserId());
        assertEquals("alice@example.com", response.getEmail());
    }

    @Test
    void rejectsInvalidPassword() {
        User user = User.builder()
                .id(1L)
                .email("alice@example.com")
                .password("encoded")
                .build();

        LoginRequest request = new LoginRequest();
        request.setEmail("alice@example.com");
        request.setPassword("wrong");

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "encoded")).thenReturn(false);

        assertThrows(InvalidCredentialsException.class, () -> userService.loginUser(request));
    }
}
