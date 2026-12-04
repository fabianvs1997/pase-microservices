package com.pase.auth_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "New user credentials")
public record RegisterRequest(
        @Schema(example = "dispatcher@example.com")
        @NotBlank @Email @Size(max = 255) String email,
        @Schema(example = "S3cure-Passw0rd")
        @NotBlank @Size(min = 8, max = 72) String password) {
}
