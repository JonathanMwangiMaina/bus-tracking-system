package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record BusLocationResponse(
        @JsonProperty("busId") String busId,
        @JsonProperty("latitude") double latitude,
        @JsonProperty("longitude") double longitude,
        @JsonProperty("accuracyMeters") Float accuracyMeters,
        @JsonProperty("speedMetersPerSecond") Float speedMetersPerSecond,
        @JsonProperty("headingDegrees") Float headingDegrees,
        @JsonProperty("recordedAt") String recordedAt,
        @JsonProperty("receivedAt") String receivedAt
) {}