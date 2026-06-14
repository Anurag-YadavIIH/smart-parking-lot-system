package com.example.parking.exception;

import com.example.parking.domain.VehicleType;

public class LotFullException extends RuntimeException {

    public LotFullException(VehicleType vehicleType) {
        super("No available spot for vehicle type: " + vehicleType);
    }
}
