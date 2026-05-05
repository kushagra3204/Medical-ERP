package com.medorchest.user.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class CustomErrorResponse {
    private boolean success;

    @JsonProperty("error_code")
    private String errorCode;

    private String message;
}
