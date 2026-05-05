package com.medorchest.auth.service.impl;

import com.medorchest.auth.client.UserServiceClient;
import com.medorchest.auth.dto.request.CheckUserRequest;
import com.medorchest.auth.dto.response.CheckUserResponse;
import com.medorchest.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserServiceClient userServiceClient;

    @Override
    public CheckUserResponse checkUser(CheckUserRequest request) {
        UserServiceClient.UserLookupResponse result = userServiceClient.lookupUser(
                new UserServiceClient.UserLookupRequest(request.getIdentifier())
        );

        if(!result.exists()) {
            return CheckUserResponse.builder()
                    .success(false)
                    .userExists(false)
                    .build();
        }

        return CheckUserResponse.builder()
                .success(true)
                .userExists(true)
                .userId(result.userId())
                .build();
    }
}
