package com.pase.auth_service.dto;

import com.pase.auth_service.entity.Role;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "A registered API user")
public record UserResponse(UUID id, String email, Role role) {
}
