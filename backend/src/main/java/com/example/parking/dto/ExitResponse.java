package com.example.parking.dto;

import com.example.parking.domain.TicketStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record ExitResponse(
        Long ticketId,
        String licensePlate,
        Instant entryTime,
        Instant exitTime,
        long durationMinutes,
        BigDecimal fee,
        TicketStatus status) {
}
