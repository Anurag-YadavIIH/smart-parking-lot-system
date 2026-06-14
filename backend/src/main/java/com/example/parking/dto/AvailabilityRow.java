package com.example.parking.dto;

import com.example.parking.domain.SpotStatus;
import com.example.parking.domain.SpotType;

public record AvailabilityRow(
        int floor,
        SpotType spotType,
        SpotStatus status,
        long count) {
}
