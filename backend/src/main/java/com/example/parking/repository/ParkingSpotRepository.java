package com.example.parking.repository;

import com.example.parking.domain.ParkingSpot;
import com.example.parking.domain.SpotType;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ParkingSpotRepository extends JpaRepository<ParkingSpot, Long> {

    /**
     * Locks the smallest compatible AVAILABLE spot(s) for update, skipping rows already
     * locked by concurrent transactions (SKIP LOCKED). Pass Pageable.ofSize(1) to claim one.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("""
           SELECT s FROM ParkingSpot s
           WHERE s.status = com.example.parking.domain.SpotStatus.AVAILABLE
             AND s.spotType IN :types
           ORDER BY s.spotType ASC, s.id ASC
           """)
    List<ParkingSpot> findAllocatableSpots(@Param("types") List<SpotType> types, Pageable pageable);

    @Query("""
           SELECT f.floorNumber AS floorNumber, s.spotType AS spotType, s.status AS status, COUNT(s) AS count
           FROM ParkingSpot s JOIN s.floor f
           GROUP BY f.floorNumber, s.spotType, s.status
           ORDER BY f.floorNumber ASC, s.spotType ASC, s.status ASC
           """)
    List<SpotAvailabilityProjection> getAvailabilitySummary();
}
