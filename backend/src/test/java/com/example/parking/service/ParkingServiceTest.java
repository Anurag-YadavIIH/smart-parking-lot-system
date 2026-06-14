package com.example.parking.service;

import com.example.parking.domain.SpotStatus;
import com.example.parking.domain.SpotType;
import com.example.parking.domain.TicketStatus;
import com.example.parking.domain.VehicleType;
import com.example.parking.dto.AvailabilityRow;
import com.example.parking.dto.EntryRequest;
import com.example.parking.dto.ExitRequest;
import com.example.parking.dto.ExitResponse;
import com.example.parking.dto.TicketResponse;
import com.example.parking.exception.LotFullException;
import com.example.parking.exception.TicketNotFoundException;
import com.example.parking.exception.VehicleAlreadyParkedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class ParkingServiceTest {

    @Autowired
    private ParkingService parkingService;

    private String plate() {
        return "TEST-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    @Test
    void checkIn_assignsCompactSpotForCar_andCreatesActiveTicket() {
        TicketResponse response = parkingService.checkIn(new EntryRequest(plate(), VehicleType.CAR));

        assertThat(response.status()).isEqualTo(TicketStatus.ACTIVE);
        assertThat(response.spot().spotType()).isEqualTo(SpotType.COMPACT);
        assertThat(response.entryTime()).isNotNull();
        assertThat(response.exitTime()).isNull();
        assertThat(response.fee()).isNull();
    }

    @Test
    void checkIn_sameVehicleTwice_throwsVehicleAlreadyParked() {
        String plate = plate();
        parkingService.checkIn(new EntryRequest(plate, VehicleType.CAR));

        assertThatThrownBy(() -> parkingService.checkIn(new EntryRequest(plate, VehicleType.CAR)))
                .isInstanceOf(VehicleAlreadyParkedException.class);
    }

    @Test
    void checkOut_freesSpotAndCompletesTicket_withinGracePeriodIsFree() {
        String plate = plate();
        parkingService.checkIn(new EntryRequest(plate, VehicleType.CAR));

        ExitResponse response = parkingService.checkOut(new ExitRequest(plate));

        assertThat(response.licensePlate()).isEqualTo(plate);
        assertThat(response.status()).isEqualTo(TicketStatus.COMPLETED);
        assertThat(response.fee()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.exitTime()).isNotNull();

        // spot was freed, so the same vehicle can check in again immediately
        TicketResponse second = parkingService.checkIn(new EntryRequest(plate, VehicleType.CAR));
        assertThat(second.status()).isEqualTo(TicketStatus.ACTIVE);
    }

    @Test
    void checkOut_noActiveTicket_throwsTicketNotFound() {
        assertThatThrownBy(() -> parkingService.checkOut(new ExitRequest(plate())))
                .isInstanceOf(TicketNotFoundException.class);
    }

    @Test
    void getAvailability_reflectsOccupancyAfterCheckIn() {
        long compactAvailableBefore = countCompactAvailable(parkingService.getAvailability());

        parkingService.checkIn(new EntryRequest(plate(), VehicleType.CAR));

        long compactAvailableAfter = countCompactAvailable(parkingService.getAvailability());
        assertThat(compactAvailableAfter).isEqualTo(compactAvailableBefore - 1);
    }

    private long countCompactAvailable(List<AvailabilityRow> rows) {
        return rows.stream()
                .filter(r -> r.spotType() == SpotType.COMPACT && r.status() == SpotStatus.AVAILABLE)
                .mapToLong(AvailabilityRow::count)
                .sum();
    }

    @Test
    void getActiveVehicles_includesCheckedInVehicle() {
        String plate = plate();
        parkingService.checkIn(new EntryRequest(plate, VehicleType.CAR));

        assertThat(parkingService.getActiveVehicles())
                .extracting(TicketResponse::licensePlate)
                .contains(plate);
    }

    @Test
    void getTicket_returnsTicketDetails() {
        String plate = plate();
        TicketResponse created = parkingService.checkIn(new EntryRequest(plate, VehicleType.CAR));

        TicketResponse fetched = parkingService.getTicket(created.ticketId());

        assertThat(fetched.licensePlate()).isEqualTo(plate);
        assertThat(fetched.spot().spotType()).isEqualTo(SpotType.COMPACT);
    }

    @Test
    void checkIn_throwsLotFull_whenNoCompatibleSpotAvailable() {
        // Seed data has exactly 6 LARGE spots, the only type compatible with BUS.
        for (int i = 0; i < 6; i++) {
            parkingService.checkIn(new EntryRequest(plate(), VehicleType.BUS));
        }

        assertThatThrownBy(() -> parkingService.checkIn(new EntryRequest(plate(), VehicleType.BUS)))
                .isInstanceOf(LotFullException.class);
    }
}
