package com.medorchest.user.controller;

import com.medorchest.user.dto.request.DeleteAccountRequest;
import com.medorchest.user.dto.request.UpdateProfileRequest;
import com.medorchest.user.dto.response.DeleteAccountResponse;
import com.medorchest.user.dto.response.GetUserResponse;
import com.medorchest.user.dto.response.UpdateProfileResponse;
import com.medorchest.user.exception.InvalidRequestException;
import com.medorchest.user.service.UserProfileService;
import com.medorchest.user.util.AppUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users/me")
public class UserProfileController {

    private final UserProfileService userProfileService;

    @GetMapping
    public ResponseEntity<GetUserResponse> getMyProfile(
            @RequestHeader("X-User-Id") String userId
    ) {
        return ResponseEntity
                .status(HttpStatus.OK)
                .body(userProfileService.getMyProfile(AppUtil.parseUserId(userId)));
    }

    @PatchMapping
    public ResponseEntity<UpdateProfileResponse> updateMyProfile(
            @RequestHeader("X-User-Id") String userId,
            @RequestBody UpdateProfileRequest request
    ) {
        return ResponseEntity
                .status(HttpStatus.OK)
                .body(userProfileService.updateMyProfile(AppUtil.parseUserId(userId), request));
    }

    @DeleteMapping
    public ResponseEntity<DeleteAccountResponse> deleteMyProfile(
            @RequestHeader("X-User-Id") String userId,
            @RequestBody DeleteAccountRequest request
    ) {
        return ResponseEntity
                .status(HttpStatus.OK)
                .body(userProfileService.deleteMyProfile(AppUtil.parseUserId(userId), request));
    }
}