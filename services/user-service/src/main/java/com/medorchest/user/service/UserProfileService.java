package com.medorchest.user.service;

import com.medorchest.user.dto.request.DeleteAccountRequest;
import com.medorchest.user.dto.request.UpdateProfileRequest;
import com.medorchest.user.dto.response.DeleteAccountResponse;
import com.medorchest.user.dto.response.GetUserResponse;
import com.medorchest.user.dto.response.UpdateProfileResponse;

import java.util.UUID;

public interface UserProfileService {
    GetUserResponse getMyProfile(UUID userId);
    UpdateProfileResponse updateMyProfile(UUID userId, UpdateProfileRequest request);
    DeleteAccountResponse deleteMyProfile(UUID userId, DeleteAccountRequest request);
}