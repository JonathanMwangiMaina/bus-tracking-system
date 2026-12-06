package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record BusResponse(
        @JsonProperty("id") String id,
        @JsonProperty("routeId") String routeId,
        @JsonProperty("driverId") Long driverId,
        @JsonProperty("latitude") double latitude,
        @JsonProperty("longitude") double longitude,
        @JsonProperty("passengers") int passengers,
        @JsonProperty("capacity") int capacity,
        @JsonProperty("status") String status,
        @JsonProperty("headingDegrees") Float headingDegrees,
        @JsonProperty("speedMps") Float speedMps,
        @JsonProperty("accuracyM") Float accuracyM,
        @JsonProperty("recordedAt") String recordedAt,
        @JsonProperty("updatedAt") String updatedAt
) {}