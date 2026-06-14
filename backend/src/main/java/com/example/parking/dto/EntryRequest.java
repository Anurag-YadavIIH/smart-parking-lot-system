package com.example.parking.dto;

import com.example.parking.domain.VehicleType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record EntryRequest(
        @NotBlank String licensePlate,
        @NotNull VehicleType vehicleType) {
}
