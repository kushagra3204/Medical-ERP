package com.medorchest.auth.client;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.UUID;

@FeignClient(name = "user-service")
public interface UserServiceClient {
    @PostMapping("/api/v1/users/lookup")
    UserLookupResponse lookupUser(@RequestBody UserLookupRequest request);

    @PostMapping("/api/v1/users")
    CreateUserResponse createUser(@RequestBody CreateUserRequest request);

    @PostMapping("/api/v1/users/verify-password")
    VerifyPasswordResponse verifyPassword(@RequestBody VerifyPasswordRequest request);

    @PatchMapping("/api/v1/users/{id}/password")
    void resetPassword(@PathVariable("id") String userId,
                       @RequestBody ResetPasswordRequest request);


    /**
     * REQUESTS
     */
    record UserLookupRequest(String identifier) {}
    record VerifyPasswordRequest(String identifier, String password) {}
    record ResetPasswordRequest(@JsonProperty("new_password") String newPassword) {}

    @Data
    @Builder
    class CreateUserRequest {
        private String name;
        private String email;
        private String mobile;
        private String password;
    }

    /**
     * RESPONSES
     */
    record UserLookupResponse(boolean exists, UUID userId) {}
    record CreateUserResponse(UUID userId, String name, String email, String mobile) {}
    record VerifyPasswordResponse(boolean valid, UUID userId, String name, String email, String mobile) {}


}
