package com.medorchest.user.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class UserLookupRequest {
    @NotBlank(message = "Identifier is required")
    private String identifier;
}