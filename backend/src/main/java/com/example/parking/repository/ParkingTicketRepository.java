package com.example.parking.repository;

import com.example.parking.domain.ParkingTicket;
import com.example.parking.domain.TicketStatus;
import com.example.parking.domain.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ParkingTicketRepository extends JpaRepository<ParkingTicket, Long> {

    boolean existsByVehicleAndStatus(Vehicle vehicle, TicketStatus status);

    @Query("""
           SELECT t FROM ParkingTicket t
           JOIN FETCH t.vehicle v
           JOIN FETCH t.spot s
           JOIN FETCH s.floor f
           WHERE v.licensePlate = :licensePlate AND t.status = :status
           """)
    Optional<ParkingTicket> findByLicensePlateAndStatus(@Param("licensePlate") String licensePlate,
                                                         @Param("status") TicketStatus status);

    @Query("""
           SELECT t FROM ParkingTicket t
           JOIN FETCH t.vehicle v
           JOIN FETCH t.spot s
           JOIN FETCH s.floor f
           WHERE t.status = :status
           ORDER BY t.entryTime ASC
           """)
    List<ParkingTicket> findAllByStatusWithDetails(@Param("status") TicketStatus status);

    @Query("""
           SELECT t FROM ParkingTicket t
           JOIN FETCH t.vehicle v
           JOIN FETCH t.spot s
           JOIN FETCH s.floor f
           WHERE t.id = :id
           """)
    Optional<ParkingTicket> findByIdWithDetails(@Param("id") Long id);
}
