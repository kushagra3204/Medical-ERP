package com.medorchest.auth.service;

import com.medorchest.auth.dto.request.CheckUserRequest;
import com.medorchest.auth.dto.response.CheckUserResponse;

public interface AuthService {
    CheckUserResponse checkUser(CheckUserRequest request);
}
