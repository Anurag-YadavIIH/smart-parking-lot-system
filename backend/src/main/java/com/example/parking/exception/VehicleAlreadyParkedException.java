package com.example.parking.exception;

public class VehicleAlreadyParkedException extends RuntimeException {

    public VehicleAlreadyParkedException(String licensePlate) {
        super("Vehicle " + licensePlate + " already has an active parking ticket");
    }
}
