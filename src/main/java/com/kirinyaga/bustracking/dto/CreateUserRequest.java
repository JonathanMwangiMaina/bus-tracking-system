package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;

public record CreateUserRequest(
        @NotBlank @Size(min = 3, max = 50)
        @JsonProperty("username") String username,

        @NotBlank @Size(min = 8, max = 100)
        @JsonProperty("password") String password,

        @NotBlank @Pattern(regexp = "STUDENT|DRIVER|ADMIN")
        @JsonProperty("role") String role,

        @JsonProperty("assignedBusId") String assignedBusId
) {}