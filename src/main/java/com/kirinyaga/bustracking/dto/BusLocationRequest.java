package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;

public record BusLocationRequest(
        @NotNull @DecimalMin("-90") @DecimalMax("90")
        @JsonProperty("latitude") Double latitude,

        @NotNull @DecimalMin("-180") @DecimalMax("180")
        @JsonProperty("longitude") Double longitude,

        @JsonProperty("accuracyMeters") Float accuracyMeters,

        @JsonProperty("speedMetersPerSecond") Float speedMetersPerSecond,

        @JsonProperty("headingDegrees") Float headingDegrees,

        @JsonProperty("recordedAt") String recordedAt
) {}