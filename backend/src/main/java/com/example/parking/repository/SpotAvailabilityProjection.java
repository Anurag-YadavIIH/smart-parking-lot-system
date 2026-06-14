package com.example.parking.repository;

import com.example.parking.domain.SpotStatus;
import com.example.parking.domain.SpotType;

public interface SpotAvailabilityProjection {

    Integer getFloorNumber();

    SpotType getSpotType();

    SpotStatus getStatus();

    Long getCount();
}
