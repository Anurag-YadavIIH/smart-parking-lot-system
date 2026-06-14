package com.example.parking.service;

import com.example.parking.domain.ParkingSpot;
import com.example.parking.domain.ParkingTicket;
import com.example.parking.domain.TicketStatus;
import com.example.parking.domain.Vehicle;
import com.example.parking.dto.AvailabilityRow;
import com.example.parking.dto.EntryRequest;
import com.example.parking.dto.ExitRequest;
import com.example.parking.dto.ExitResponse;
import com.example.parking.dto.SpotSummary;
import com.example.parking.dto.TicketResponse;
import com.example.parking.exception.TicketNotFoundException;
import com.example.parking.exception.VehicleAlreadyParkedException;
import com.example.parking.repository.ParkingSpotRepository;
import com.example.parking.repository.ParkingTicketRepository;
import com.example.parking.repository.VehicleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class ParkingService {

    private final VehicleRepository vehicleRepository;
    private final ParkingTicketRepository ticketRepository;
    private final ParkingSpotRepository spotRepository;
    private final AllocationService allocationService;
    private final FeeService feeService;

    public ParkingService(VehicleRepository vehicleRepository,
                           ParkingTicketRepository ticketRepository,
                           ParkingSpotRepository spotRepository,
                           AllocationService allocationService,
                           FeeService feeService) {
        this.vehicleRepository = vehicleRepository;
        this.ticketRepository = ticketRepository;
        this.spotRepository = spotRepository;
        this.allocationService = allocationService;
        this.feeService = feeService;
    }

    @Transactional
    public TicketResponse checkIn(EntryRequest request) {
        Vehicle vehicle = vehicleRepository.findByLicensePlate(request.licensePlate())
                .orElseGet(() -> {
                    Vehicle created = new Vehicle();
                    created.setLicensePlate(request.licensePlate());
                    created.setVehicleType(request.vehicleType());
                    return vehicleRepository.save(created);
                });

        if (ticketRepository.existsByVehicleAndStatus(vehicle, TicketStatus.ACTIVE)) {
            throw new VehicleAlreadyParkedException(request.licensePlate());
        }

        ParkingSpot spot = allocationService.allocateSpot(request.vehicleType());

        ParkingTicket ticket = new ParkingTicket();
        ticket.setVehicle(vehicle);
        ticket.setSpot(spot);
        ticket.setEntryTime(Instant.now());
        ticket.setStatus(TicketStatus.ACTIVE);
        ticket = ticketRepository.save(ticket);

        return toTicketResponse(ticket, vehicle, spot);
    }

    @Transactional
    public ExitResponse checkOut(ExitRequest request) {
        ParkingTicket ticket = ticketRepository
                .findByLicensePlateAndStatus(request.licensePlate(), TicketStatus.ACTIVE)
                .orElseThrow(() -> new TicketNotFoundException(
                        "No active ticket found for license plate: " + request.licensePlate()));

        Instant exitTime = Instant.now();
        BigDecimal fee = feeService.calculateFee(
                ticket.getVehicle().getVehicleType(), ticket.getEntryTime(), exitTime);

        ticket.setExitTime(exitTime);
        ticket.setFee(fee);
        ticket.setStatus(TicketStatus.COMPLETED);
        ticketRepository.save(ticket);

        allocationService.releaseSpot(ticket.getSpot());

        long durationMinutes = Duration.between(ticket.getEntryTime(), exitTime).toMinutes();

        return new ExitResponse(ticket.getId(), request.licensePlate(), ticket.getEntryTime(), exitTime,
                durationMinutes, fee, ticket.getStatus());
    }

    @Transactional(readOnly = true)
    public List<AvailabilityRow> getAvailability() {
        return spotRepository.getAvailabilitySummary().stream()
                .map(row -> new AvailabilityRow(row.getFloorNumber(), row.getSpotType(), row.getStatus(), row.getCount()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> getActiveVehicles() {
        return ticketRepository.findAllByStatusWithDetails(TicketStatus.ACTIVE).stream()
                .map(ticket -> toTicketResponse(ticket, ticket.getVehicle(), ticket.getSpot()))
                .toList();
    }

    @Transactional(readOnly = true)
    public TicketResponse getTicket(Long ticketId) {
        ParkingTicket ticket = ticketRepository.findByIdWithDetails(ticketId)
                .orElseThrow(() -> new TicketNotFoundException("No ticket found with id: " + ticketId));
        return toTicketResponse(ticket, ticket.getVehicle(), ticket.getSpot());
    }

    private TicketResponse toTicketResponse(ParkingTicket ticket, Vehicle vehicle, ParkingSpot spot) {
        SpotSummary spotSummary = new SpotSummary(
                spot.getFloor().getFloorNumber(), spot.getSpotNumber(), spot.getSpotType());
        return new TicketResponse(ticket.getId(), vehicle.getLicensePlate(), vehicle.getVehicleType(),
                spotSummary, ticket.getEntryTime(), ticket.getExitTime(), ticket.getStatus(), ticket.getFee());
    }
}
