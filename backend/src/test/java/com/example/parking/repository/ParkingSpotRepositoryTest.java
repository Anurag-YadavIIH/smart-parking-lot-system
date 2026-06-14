package com.example.parking.repository;

import com.example.parking.domain.ParkingFloor;
import com.example.parking.domain.ParkingLot;
import com.example.parking.domain.ParkingSpot;
import com.example.parking.domain.SpotStatus;
import com.example.parking.domain.SpotType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace.NONE;

@DataJpaTest
@AutoConfigureTestDatabase(replace = NONE)
class ParkingSpotRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private ParkingSpotRepository spotRepository;

    private ParkingFloor floor;

    @BeforeEach
    void setUp() {
        // This runs against the real seeded Postgres DB (no H2), which already has AVAILABLE
        // spots from data.sql. Take those out of the running so findAllocatableSpots only sees
        // the spots this test creates; @DataJpaTest rolls everything back afterwards.
        spotRepository.findAll().forEach(s -> s.setStatus(SpotStatus.OUT_OF_SERVICE));

        ParkingLot lot = new ParkingLot();
        lot.setName("Test Lot " + System.nanoTime());
        entityManager.persist(lot);

        floor = new ParkingFloor();
        floor.setLot(lot);
        floor.setFloorNumber((int) (System.nanoTime() % 1_000_000));
        entityManager.persist(floor);
    }

    private ParkingSpot spot(String spotNumber, SpotType type, SpotStatus status) {
        ParkingSpot spot = new ParkingSpot();
        spot.setFloor(floor);
        spot.setSpotNumber(spotNumber);
        spot.setSpotType(type);
        spot.setStatus(status);
        return entityManager.persist(spot);
    }

    @Test
    void findAllocatableSpots_returnsSmallestCompatibleAvailableSpotFirst() {
        spot("L-1", SpotType.LARGE, SpotStatus.AVAILABLE);
        ParkingSpot compact = spot("C-1", SpotType.COMPACT, SpotStatus.AVAILABLE);
        spot("C-2", SpotType.COMPACT, SpotStatus.OCCUPIED);
        entityManager.flush();

        List<ParkingSpot> candidates = spotRepository.findAllocatableSpots(
                List.of(SpotType.COMPACT, SpotType.LARGE), PageRequest.of(0, 1));

        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).getId()).isEqualTo(compact.getId());
    }

    @Test
    void findAllocatableSpots_returnsEmpty_whenNoneAvailable() {
        spot("L-2", SpotType.LARGE, SpotStatus.OCCUPIED);
        entityManager.flush();

        List<ParkingSpot> candidates = spotRepository.findAllocatableSpots(
                List.of(SpotType.LARGE), PageRequest.of(0, 1));

        assertThat(candidates).isEmpty();
    }

    @Test
    void getAvailabilitySummary_groupsByFloorSpotTypeAndStatus() {
        spot("C-3", SpotType.COMPACT, SpotStatus.AVAILABLE);
        spot("C-4", SpotType.COMPACT, SpotStatus.AVAILABLE);
        spot("L-3", SpotType.LARGE, SpotStatus.OCCUPIED);
        entityManager.flush();

        List<SpotAvailabilityProjection> summary = spotRepository.getAvailabilitySummary();

        long availableCompactOnThisFloor = summary.stream()
                .filter(row -> row.getFloorNumber().equals(floor.getFloorNumber()))
                .filter(row -> row.getSpotType() == SpotType.COMPACT)
                .filter(row -> row.getStatus() == SpotStatus.AVAILABLE)
                .mapToLong(SpotAvailabilityProjection::getCount)
                .sum();

        assertThat(availableCompactOnThisFloor).isEqualTo(2L);
    }
}
