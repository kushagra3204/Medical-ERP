package com.medorchest.user.service.impl;

import com.medorchest.user.dto.request.CreateUserRequest;
import com.medorchest.user.dto.request.ResetPasswordRequest;
import com.medorchest.user.dto.request.UserLookupRequest;
import com.medorchest.user.dto.request.VerifyPasswordRequest;
import com.medorchest.user.dto.response.CreateUserResponse;
import com.medorchest.user.dto.response.ResetPasswordResponse;
import com.medorchest.user.dto.response.UserLookupResponse;
import com.medorchest.user.dto.response.VerifyPasswordResponse;
import com.medorchest.user.entity.User;
import com.medorchest.user.exception.InvalidRequestException;
import com.medorchest.user.exception.UserAlreadyExistsException;
import com.medorchest.user.repository.UserRepository;
import com.medorchest.user.service.UserAuthService;
import com.medorchest.user.util.PasswordUtil;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserAuthServiceImpl implements UserAuthService {

    private final UserRepository userRepository;

    @Override
    public UserLookupResponse lookup(UserLookupRequest request) {
        String identifier = request.getIdentifier();

        Optional<User> userOpt = userRepository.findByIdentifier(identifier);

        if(userOpt.isEmpty()) {
            return UserLookupResponse.builder()
                    .exists(false)
                    .build();
        }

        User user = userOpt.get();

        return UserLookupResponse.builder()
                .userId(user.getId())
                .exists(true)
                .build();
    }

    @Override
    @Transactional
    public CreateUserResponse createAccount(CreateUserRequest request) {
        if ((request.getEmail() == null || request.getEmail().isBlank()) &&
            (request.getMobile() == null || request.getMobile().isBlank())) {
            throw new InvalidRequestException("Email or mobile is required");
        }

        Optional<User> existingUser = userRepository.findByEmailOrMobile(request.getEmail(), request.getMobile());

        if (existingUser.isPresent()) {
            throw new UserAlreadyExistsException();
        }

        User user = new User();
        user.setName(request.getName());
        user.setEmail(request.getEmail());
        user.setMobile(request.getMobile());

        if (request.getPassword() != null && !request.getPassword().isBlank()) {
            user.setPasswordHash(PasswordUtil.hash(request.getPassword()));
        }

        User savedUser = userRepository.save(user);

        return CreateUserResponse.builder()
                .userId(savedUser.getId())
                .name(savedUser.getName())
                .email(savedUser.getEmail())
                .mobile(savedUser.getMobile())
                .build();
    }

    @Override
    public VerifyPasswordResponse verifyPassword(VerifyPasswordRequest request) {
        Optional<User> userOpt = userRepository.findByIdentifier(request.getIdentifier());

        if (userOpt.isEmpty()) {
            return VerifyPasswordResponse.builder()
                    .valid(false)
                    .build();
        }

        User user = userOpt.get();

        if(!PasswordUtil.matches(request.getPassword(), user.getPasswordHash())) {
            return VerifyPasswordResponse.builder()
                    .valid(false)
                    .build();
        }

        return VerifyPasswordResponse.builder()
                .valid(true)
                .userId(user.getId())
                .name(user.getName())
                .email(user.getEmail())
                .mobile(user.getMobile())
                .build();
    }

    @Override
    @Transactional
    public ResetPasswordResponse resetPassword(String userId, ResetPasswordRequest request) {
        User user = userRepository
                .findById(UUID.fromString(userId))
                .orElseThrow(() -> new InvalidRequestException("User not found"));

        if (PasswordUtil.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw new InvalidRequestException("New password cannot be same as old password");
        }

        String hashedPassword = PasswordUtil.hash(request.getNewPassword());

        user.setPasswordHash(hashedPassword);
        userRepository.save(user);

        return ResetPasswordResponse.builder()
                .success(true)
                .build();
    }
}