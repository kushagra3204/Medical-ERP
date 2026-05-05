package com.medorchest.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CheckUserRequest {
    @NotBlank(message = "Identifier is required")
    private String identifier;
}