package com.medorchest.user.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

@Data
@Builder
public class UpdateProfileResponse {
    private boolean success;
    private UserData user;

    @Data
    @Builder
    public static class UserData {
        @JsonProperty("user_id")
        private UUID userId;

        private String name;

        @JsonProperty("avatar_url")
        private String avatarUrl;

        @JsonProperty("updated_at")
        private Instant updatedAt;
    }
}
