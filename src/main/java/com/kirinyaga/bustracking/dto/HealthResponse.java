package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record HealthResponse(
        @JsonProperty("status") String status,
        @JsonProperty("checks") Checks checks,
        @JsonProperty("timestamp") String timestamp
) {
    public record Checks(
            @JsonProperty("database") String database,
            @JsonProperty("databaseWritable") boolean databaseWritable
    ) {}
}