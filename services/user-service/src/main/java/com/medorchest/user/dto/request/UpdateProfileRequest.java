package com.medorchest.user.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class UpdateProfileRequest {
    private String name;

    @JsonProperty("avatar_url")
    private String avatarUrl;
}