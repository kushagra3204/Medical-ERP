package com.medorchest.user.controller;

import com.medorchest.user.dto.request.CreateUserRequest;
import com.medorchest.user.dto.request.ResetPasswordRequest;
import com.medorchest.user.dto.request.UserLookupRequest;
import com.medorchest.user.dto.request.VerifyPasswordRequest;
import com.medorchest.user.dto.response.CreateUserResponse;
import com.medorchest.user.dto.response.ResetPasswordResponse;
import com.medorchest.user.dto.response.UserLookupResponse;
import com.medorchest.user.dto.response.VerifyPasswordResponse;
import com.medorchest.user.service.UserAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
public class UserAuthController {

    private final UserAuthService userAuthService;

    @PostMapping
    public ResponseEntity<CreateUserResponse> createAccount(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(userAuthService.createAccount(request));
    }

    @PostMapping("/lookup")
    public ResponseEntity<UserLookupResponse> lookup(@Valid @RequestBody UserLookupRequest request) {
        return ResponseEntity
                .status(HttpStatus.OK)
                .body(userAuthService.lookup(request));
    }

    @PostMapping("/verify-password")
    public ResponseEntity<VerifyPasswordResponse> verifyPassword(
            @Valid @RequestBody VerifyPasswordRequest request
    ) {
        return ResponseEntity
                .status(HttpStatus.OK)
                .body(userAuthService.verifyPassword(request));
    }

    @PatchMapping("/{userId}/password")
    public ResponseEntity<ResetPasswordResponse> resetPassword(
            @PathVariable String userId,
            @Valid @RequestBody ResetPasswordRequest request
    ) {
        return ResponseEntity
                .status(HttpStatus.OK)
                .body(userAuthService.resetPassword(userId, request));
    }
}