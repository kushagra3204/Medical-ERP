package com.medorchest.user.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CreateUserRequest {
    @NotBlank(message = "Name is required")
    private String name;

    @Email(message = "Invalid Email Format")
    private String email;

    private String mobile;

    @NotBlank(message = "Password is required")
    private String password;
}
