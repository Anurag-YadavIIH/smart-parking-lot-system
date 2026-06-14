package com.example.parking.service;

import com.example.parking.domain.ParkingSpot;
import com.example.parking.domain.SpotStatus;
import com.example.parking.domain.SpotType;
import com.example.parking.domain.VehicleType;
import com.example.parking.dto.EntryRequest;
import com.example.parking.dto.ExitRequest;
import com.example.parking.dto.TicketResponse;
import com.example.parking.exception.LotFullException;
import com.example.parking.repository.ParkingSpotRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DESIGN.md §10: with exactly one compatible spot available, 50 simultaneous
 * check-ins for the same vehicle type must yield exactly one success and 49
 * LotFullExceptions - proof the PESSIMISTIC_WRITE + SKIP LOCKED allocation
 * never double-books a spot. Runs without @Transactional so each check-in
 * gets its own connection/transaction, as it would in production.
 */
@SpringBootTest
class ConcurrencyTest {

    @Autowired
    private ParkingService parkingService;

    @Autowired
    private ParkingSpotRepository spotRepository;

    private Map<Long, SpotStatus> originalStatuses;
    private Long survivorSpotId;

    @BeforeEach
    void takeAllButOneCompatibleSpotOutOfService() {
        List<ParkingSpot> candidates = spotRepository.findAll().stream()
                .filter(s -> s.getSpotType() == SpotType.COMPACT || s.getSpotType() == SpotType.LARGE)
                .toList();

        originalStatuses = new HashMap<>();
        for (ParkingSpot spot : candidates) {
            originalStatuses.put(spot.getId(), spot.getStatus());
        }

        survivorSpotId = candidates.stream()
                .filter(s -> s.getSpotType() == SpotType.COMPACT)
                .findFirst()
                .orElseThrow()
                .getId();

        for (ParkingSpot spot : candidates) {
            spot.setStatus(spot.getId().equals(survivorSpotId) ? SpotStatus.AVAILABLE : SpotStatus.OUT_OF_SERVICE);
        }
        spotRepository.saveAll(candidates);
    }

    @AfterEach
    void restoreSpotStatuses() {
        List<ParkingSpot> candidates = spotRepository.findAllById(originalStatuses.keySet());
        for (ParkingSpot spot : candidates) {
            spot.setStatus(originalStatuses.get(spot.getId()));
        }
        spotRepository.saveAll(candidates);
    }

    @Test
    void fiftyConcurrentCheckIns_forOneAvailableSpot_exactlyOneSucceeds() throws InterruptedException {
        int attempts = 50;
        // HikariCP's default pool has 10 connections; cap worker concurrency to that so the
        // burst reuses pooled connections instead of opening 50 at once (slow/flaky under
        // Docker Desktop on Windows). Correctness (exactly one winner) is unaffected.
        ExecutorService pool = Executors.newFixedThreadPool(10);

        List<Future<TicketResponse>> results = IntStream.range(0, attempts)
                .mapToObj(i -> pool.submit(() -> {
                    String plate = "C" + String.format("%02d", i) + "-" + UUID.randomUUID().toString().substring(0, 8);
                    return parkingService.checkIn(new EntryRequest(plate, VehicleType.CAR));
                }))
                .toList();

        long successes = 0;
        long lotFull = 0;
        TicketResponse winner = null;
        for (Future<TicketResponse> future : results) {
            try {
                winner = future.get();
                successes++;
            } catch (Exception e) {
                if (e.getCause() instanceof LotFullException) {
                    lotFull++;
                } else {
                    throw new AssertionError("Unexpected check-in failure", e);
                }
            }
        }
        pool.shutdown();
        pool.awaitTermination(10, TimeUnit.SECONDS);

        assertThat(successes).isEqualTo(1);
        assertThat(lotFull).isEqualTo(attempts - 1);
        assertThat(winner).isNotNull();
        assertThat(winner.spot().spotType()).isEqualTo(SpotType.COMPACT);

        // free the spot so teardown restores a clean AVAILABLE state
        parkingService.checkOut(new ExitRequest(winner.licensePlate()));
    }
}
