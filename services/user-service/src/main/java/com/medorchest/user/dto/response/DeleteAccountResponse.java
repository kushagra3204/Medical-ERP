package com.medorchest.user.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class DeleteAccountResponse {
    private boolean success;
    private String message;

    @JsonProperty("deleted_at")
    private Instant deletedAt;
}