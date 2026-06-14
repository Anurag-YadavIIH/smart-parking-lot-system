package com.example.parking.service;

import com.example.parking.domain.ParkingSpot;
import com.example.parking.domain.SpotStatus;
import com.example.parking.domain.VehicleType;
import com.example.parking.exception.LotFullException;
import com.example.parking.repository.ParkingSpotRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AllocationService {

    private final ParkingSpotRepository spotRepository;

    public AllocationService(ParkingSpotRepository spotRepository) {
        this.spotRepository = spotRepository;
    }

    @Transactional
    public ParkingSpot allocateSpot(VehicleType vehicleType) {
        ParkingSpot spot = spotRepository
                .findAllocatableSpots(vehicleType.compatibleSpotTypes(), PageRequest.of(0, 1))
                .stream()
                .findFirst()
                .orElseThrow(() -> new LotFullException(vehicleType));

        spot.setStatus(SpotStatus.OCCUPIED);
        return spotRepository.save(spot);
    }

    @Transactional
    public void releaseSpot(ParkingSpot spot) {
        spot.setStatus(SpotStatus.AVAILABLE);
        spotRepository.save(spot);
    }
}
