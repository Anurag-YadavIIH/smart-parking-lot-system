package com.example.parking.repository;

import com.example.parking.domain.RateCard;
import com.example.parking.domain.VehicleType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RateCardRepository extends JpaRepository<RateCard, Long> {

    Optional<RateCard> findByVehicleType(VehicleType vehicleType);
}
