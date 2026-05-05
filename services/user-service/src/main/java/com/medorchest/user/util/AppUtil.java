package com.medorchest.user.util;

import com.medorchest.user.exception.InvalidRequestException;

import java.util.UUID;

public class AppUtil {
    private AppUtil() {}

    public static UUID parseUserId(String userId) {
        try {
            return UUID.fromString(userId);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("Invalid X-User-Id header");
        }
    }
}