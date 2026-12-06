package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record RouteResponse(
        @JsonProperty("id") String id,
        @JsonProperty("name") String name,
        @JsonProperty("color") String color,
        @JsonProperty("stops") List<StopResponse> stops
) {
    public record StopResponse(
            @JsonProperty("id") String id,
            @JsonProperty("name") String name,
            @JsonProperty("latitude") double latitude,
            @JsonProperty("longitude") double longitude,
            @JsonProperty("stopOrder") int stopOrder,
            @JsonProperty("distanceFromPrevious") Double distanceFromPrevious,
            @JsonProperty("travelTimeFromPrevious") Integer travelTimeFromPrevious
    ) {}
}