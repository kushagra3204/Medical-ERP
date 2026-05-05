package com.medorchest.user.service.impl;

import com.medorchest.user.dto.request.DeleteAccountRequest;
import com.medorchest.user.dto.request.UpdateProfileRequest;
import com.medorchest.user.dto.response.DeleteAccountResponse;
import com.medorchest.user.dto.response.GetUserResponse;
import com.medorchest.user.dto.response.UpdateProfileResponse;
import com.medorchest.user.entity.User;
import com.medorchest.user.exception.InvalidRequestException;
import com.medorchest.user.exception.UserNotFoundException;
import com.medorchest.user.repository.UserRepository;
import com.medorchest.user.service.UserProfileService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserProfileServiceImpl implements UserProfileService {

    private final UserRepository userRepository;

    @Override
    public GetUserResponse getMyProfile(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        return GetUserResponse.builder()
                .userId(user.getId())
                .name(user.getName())
                .email(user.getEmail())
                .mobile(user.getMobile())
                .avatarUrl(user.getAvatarUrl())
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .build();

    }

    @Override
    @Transactional
    public UpdateProfileResponse updateMyProfile(UUID userId, UpdateProfileRequest request) {
        if ((request.getName() == null || request.getName().isBlank()) &&
                request.getAvatarUrl() == null) {
            throw new InvalidRequestException("At least one field (name or avatar_url) must be provided");
        }

        User user = userRepository
                .findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        if (request.getName() != null && !request.getName().isBlank()) {
            user.setName(request.getName());
        }
        if (request.getAvatarUrl() != null) {
            user.setAvatarUrl(request.getAvatarUrl());
        }

        User savedUser = userRepository.save(user);

        return UpdateProfileResponse.builder()
                .success(true)
                .user(UpdateProfileResponse.UserData.builder()
                        .userId(savedUser.getId())
                        .name(savedUser.getName())
                        .avatarUrl(savedUser.getAvatarUrl())
                        .updatedAt(savedUser.getUpdatedAt())
                        .build())
                .build();
    }

    @Override
    @Transactional
    public DeleteAccountResponse deleteMyProfile(UUID userId, DeleteAccountRequest request) {
        User user = userRepository
                .findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        if (request != null && request.getReason() != null && !request.getReason().isBlank()) {
            user.setDeletionReason(request.getReason());
            userRepository.save(user);
        }

        userRepository.delete(user);

        return DeleteAccountResponse.builder()
                .success(true)
                .message("Your account has been deactivated")
                .deletedAt(Instant.now())
                .build();
    }
}
