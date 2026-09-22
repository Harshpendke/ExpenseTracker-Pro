package com.harsh.expensetracker.service;

import com.harsh.expensetracker.dto.LoginRequest;
import com.harsh.expensetracker.dto.LoginResponse;
import com.harsh.expensetracker.dto.UserRegistrationRequest;
import com.harsh.expensetracker.dto.UserResponse;

public interface UserService {

    UserResponse registerUser(UserRegistrationRequest request);

    LoginResponse loginUser(LoginRequest request);

    UserResponse findUserByEmail(String email);
}