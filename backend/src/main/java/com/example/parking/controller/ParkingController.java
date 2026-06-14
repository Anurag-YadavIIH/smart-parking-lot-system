package com.example.parking.controller;

import com.example.parking.dto.AvailabilityRow;
import com.example.parking.dto.EntryRequest;
import com.example.parking.dto.ExitRequest;
import com.example.parking.dto.ExitResponse;
import com.example.parking.dto.TicketResponse;
import com.example.parking.service.ParkingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/parking")
public class ParkingController {

    private final ParkingService parkingService;

    public ParkingController(ParkingService parkingService) {
        this.parkingService = parkingService;
    }

    @PostMapping("/entry")
    @ResponseStatus(HttpStatus.CREATED)
    public TicketResponse checkIn(@Valid @RequestBody EntryRequest request) {
        return parkingService.checkIn(request);
    }

    @PostMapping("/exit")
    public ExitResponse checkOut(@Valid @RequestBody ExitRequest request) {
        return parkingService.checkOut(request);
    }

    @GetMapping("/availability")
    public List<AvailabilityRow> getAvailability() {
        return parkingService.getAvailability();
    }

    @GetMapping("/tickets/{id}")
    public TicketResponse getTicket(@PathVariable Long id) {
        return parkingService.getTicket(id);
    }

    @GetMapping("/active")
    public List<TicketResponse> getActiveVehicles() {
        return parkingService.getActiveVehicles();
    }
}
