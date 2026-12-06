package com.kirinyaga.bustracking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Min;

public record PassengerUpdateRequest(
        @NotNull @Min(1)
        @JsonProperty("delta") Integer delta
) {}