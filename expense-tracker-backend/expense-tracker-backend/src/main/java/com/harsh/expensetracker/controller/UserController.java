package com.harsh.expensetracker.controller;

import com.harsh.expensetracker.dto.LoginRequest;
import com.harsh.expensetracker.dto.LoginResponse;
import com.harsh.expensetracker.dto.UserRegistrationRequest;
import com.harsh.expensetracker.dto.UserResponse;
import com.harsh.expensetracker.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
@CrossOrigin("*")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/register")
    public ResponseEntity<UserResponse> registerUser(
            @Valid @RequestBody UserRegistrationRequest request) {

        UserResponse response = userService.registerUser(request);

        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> loginUser(
            @Valid @RequestBody LoginRequest request) {

        LoginResponse response = userService.loginUser(request);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/search")
    public ResponseEntity<UserResponse> findUserByEmail(
            @RequestParam String email) {

        UserResponse response = userService.findUserByEmail(email);

        return ResponseEntity.ok(response);
    }
}