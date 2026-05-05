package com.medorchest.user.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Data;

import java.util.UUID;

@Data
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class VerifyPasswordResponse {
    private boolean valid;
    private UUID userId;
    private String name;
    private String email;
    private String mobile;
}
