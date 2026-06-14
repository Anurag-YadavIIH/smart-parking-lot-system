package com.example.parking.service;

import com.example.parking.domain.RateCard;
import com.example.parking.domain.VehicleType;
import com.example.parking.fee.FeeStrategy;
import com.example.parking.repository.RateCardRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;

@Service
public class FeeService {

    private final RateCardRepository rateCardRepository;
    private final FeeStrategy feeStrategy;

    public FeeService(RateCardRepository rateCardRepository, FeeStrategy feeStrategy) {
        this.rateCardRepository = rateCardRepository;
        this.feeStrategy = feeStrategy;
    }

    public BigDecimal calculateFee(VehicleType vehicleType, Instant entryTime, Instant exitTime) {
        RateCard rateCard = rateCardRepository.findByVehicleType(vehicleType)
                .orElseThrow(() -> new IllegalStateException(
                        "No rate card configured for vehicle type: " + vehicleType));
        return feeStrategy.calculate(entryTime, exitTime, rateCard);
    }
}
