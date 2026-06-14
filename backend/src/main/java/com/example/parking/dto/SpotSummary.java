package com.example.parking.dto;

import com.example.parking.domain.SpotType;

public record SpotSummary(
        int floor,
        String spotNumber,
        SpotType spotType) {
}
