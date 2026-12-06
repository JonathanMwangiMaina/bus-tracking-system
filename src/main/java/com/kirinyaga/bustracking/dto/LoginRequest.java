package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank @Size(min = 3, max = 50)
        @JsonProperty("username") String username,

        @NotBlank @Size(min = 4, max = 100)
        @JsonProperty("password") String password
) {}