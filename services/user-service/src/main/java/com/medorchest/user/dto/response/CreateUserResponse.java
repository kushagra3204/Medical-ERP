package com.medorchest.user.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

@Data
@Builder
public class CreateUserResponse {
    private UUID userId;
    private String name;
    private String email;
    private String mobile;
}