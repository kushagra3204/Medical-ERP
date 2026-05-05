package com.medorchest.user.service;


import com.medorchest.user.dto.request.CreateUserRequest;
import com.medorchest.user.dto.request.ResetPasswordRequest;
import com.medorchest.user.dto.request.UserLookupRequest;
import com.medorchest.user.dto.request.VerifyPasswordRequest;
import com.medorchest.user.dto.response.CreateUserResponse;
import com.medorchest.user.dto.response.ResetPasswordResponse;
import com.medorchest.user.dto.response.UserLookupResponse;
import com.medorchest.user.dto.response.VerifyPasswordResponse;

public interface UserAuthService {
    UserLookupResponse lookup(UserLookupRequest request);
    CreateUserResponse createAccount(CreateUserRequest request);
    VerifyPasswordResponse verifyPassword(VerifyPasswordRequest request);
    ResetPasswordResponse resetPassword(String userId, ResetPasswordRequest request);
}