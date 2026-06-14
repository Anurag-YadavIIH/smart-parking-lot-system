package com.example.parking.dto;

import com.example.parking.domain.TicketStatus;
import com.example.parking.domain.VehicleType;

import java.math.BigDecimal;
import java.time.Instant;

public record TicketResponse(
        Long ticketId,
        String licensePlate,
        VehicleType vehicleType,
        SpotSummary spot,
        Instant entryTime,
        Instant exitTime,
        TicketStatus status,
        BigDecimal fee) {
}
