package com.example.parking.dto;

import jakarta.validation.constraints.NotBlank;

public record ExitRequest(
        @NotBlank String licensePlate) {
}
