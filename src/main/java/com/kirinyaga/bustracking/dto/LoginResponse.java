package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record LoginResponse(
        @JsonProperty("token") String token,
        @JsonProperty("user") UserInfo user
) {
    public record UserInfo(
            @JsonProperty("id") long id,
            @JsonProperty("username") String username,
            @JsonProperty("role") String role,
            @JsonProperty("assignedBusId") String assignedBusId
    ) {}
}