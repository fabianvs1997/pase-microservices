package com.pase.auth_service.service;

import com.pase.auth_service.dto.AuthRequest;
import com.pase.auth_service.dto.AuthResponse;
import com.pase.auth_service.dto.RegisterRequest;
import com.pase.auth_service.dto.UserResponse;

public interface AuthService {

    UserResponse register(RegisterRequest request);

    AuthResponse login(AuthRequest request);

    UserResponse me(String email);
}
