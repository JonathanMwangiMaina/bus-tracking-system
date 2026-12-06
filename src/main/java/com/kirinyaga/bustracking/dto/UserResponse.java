package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record UserResponse(
        @JsonProperty("id") long id,
        @JsonProperty("username") String username,
        @JsonProperty("role") String role,
        @JsonProperty("assignedBusId") String assignedBusId,
        @JsonProperty("createdAt") String createdAt,
        @JsonProperty("updatedAt") String updatedAt
) {}