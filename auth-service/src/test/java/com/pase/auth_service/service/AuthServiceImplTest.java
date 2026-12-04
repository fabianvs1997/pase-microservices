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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    private AuthServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AuthServiceImpl(userRepository, passwordEncoder, authenticationManager, jwtService);
    }

    @Test
    void registerStoresHashedPasswordAndNormalizedEmail() {
        when(userRepository.existsByEmail("ana@example.com")).thenReturn(false);
        when(passwordEncoder.encode("S3cure-Passw0rd")).thenReturn("$2a$hash");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User user = inv.getArgument(0);
            user.setId(UUID.randomUUID());
            return user;
        });

        UserResponse response = service.register(new RegisterRequest("  Ana@Example.COM ", "S3cure-Passw0rd"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("$2a$hash");
        assertThat(saved.getValue().getEmail()).isEqualTo("ana@example.com");
        assertThat(response.role()).isEqualTo(Role.USER);
        assertThat(response.email()).isEqualTo("ana@example.com");
    }

    @Test
    void registerRejectsExistingEmail() {
        when(userRepository.existsByEmail("ana@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(new RegisterRequest("ana@example.com", "S3cure-Passw0rd")))
                .isInstanceOf(DuplicateResourceException.class);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void registerTranslatesUniqueConstraintRace() {
        when(userRepository.existsByEmail("ana@example.com")).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("$2a$hash");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException("uk"));

        assertThatThrownBy(() -> service.register(new RegisterRequest("ana@example.com", "S3cure-Passw0rd")))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void loginReturnsBearerTokenWithRole() {
        when(authenticationManager.authenticate(any())).thenReturn(UsernamePasswordAuthenticationToken.authenticated(
                "ana@example.com", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        when(jwtService.generateToken("ana@example.com", "ADMIN")).thenReturn("jwt-token");
        when(jwtService.getExpirationSeconds()).thenReturn(3600L);

        AuthResponse response = service.login(new AuthRequest("ANA@example.com", "pw"));

        assertThat(response).isEqualTo(new AuthResponse("jwt-token", "Bearer", 3600));
        ArgumentCaptor<UsernamePasswordAuthenticationToken> attempt =
                ArgumentCaptor.forClass(UsernamePasswordAuthenticationToken.class);
        verify(authenticationManager).authenticate(attempt.capture());
        assertThat(attempt.getValue().getName()).isEqualTo("ana@example.com");
    }

    @Test
    void loginPropagatesBadCredentials() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("bad"));

        assertThatThrownBy(() -> service.login(new AuthRequest("ana@example.com", "wrong")))
                .isInstanceOf(BadCredentialsException.class);
        verify(jwtService, never()).generateToken(any(), any());
    }

    @Test
    void meReturnsUserResponse() {
        User user = new User("ana@example.com", "$2a$hash", Role.USER);
        user.setId(UUID.randomUUID());
        when(userRepository.findByEmail("ana@example.com")).thenReturn(Optional.of(user));

        UserResponse response = service.me("ana@example.com");

        assertThat(response.email()).isEqualTo("ana@example.com");
        assertThat(response.role()).isEqualTo(Role.USER);
        assertThat(response.id()).isEqualTo(user.getId());
    }

    @Test
    void meWithUnknownEmailThrowsNotFound() {
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.me("nobody@example.com"))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
