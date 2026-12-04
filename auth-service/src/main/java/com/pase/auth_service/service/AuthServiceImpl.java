package com.pase.auth_service.service;

import com.pase.auth_service.dto.AuthRequest;
import com.pase.auth_service.dto.AuthResponse;
import com.pase.auth_service.dto.RegisterRequest;
import com.pase.auth_service.dto.UserResponse;
import com.pase.auth_service.entity.Role;
import com.pase.auth_service.entity.User;
import com.pase.auth_service.exception.DuplicateResourceException;
import com.pase.auth_service.exception.ResourceNotFoundException;
import com.pase.auth_service.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthServiceImpl implements AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthServiceImpl.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthServiceImpl(UserRepository userRepository, PasswordEncoder passwordEncoder,
                           AuthenticationManager authenticationManager, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Override
    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = normalize(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("User", "email", email);
        }
        try {
            User user = userRepository.saveAndFlush(
                    new User(email, passwordEncoder.encode(request.password()), Role.USER));
            log.info("User registered userId={}", user.getId());
            return new UserResponse(user.getId(), user.getEmail(), user.getRole());
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateResourceException("User", "email", email);
        }
    }

    /** @throws org.springframework.security.core.AuthenticationException on bad credentials (mapped to 401) */
    @Override
    public AuthResponse login(AuthRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalize(request.email()), request.password()));
        String role = authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority().replaceFirst("^ROLE_", ""))
                .findFirst()
                .orElse(Role.USER.name());
        String token = jwtService.generateToken(authentication.getName(), role);
        log.info("User logged in");
        return AuthResponse.bearer(token, jwtService.getExpirationSeconds());
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse me(String email) {
        return userRepository.findByEmail(normalize(email))
                .map(user -> new UserResponse(user.getId(), user.getEmail(), user.getRole()))
                .orElseThrow(() -> new ResourceNotFoundException("User", email));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
