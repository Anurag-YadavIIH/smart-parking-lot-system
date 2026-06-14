package com.example.parking.domain;

import java.util.List;

public enum VehicleType {
    MOTORCYCLE, CAR, BUS;

    /** Compatible spot types, smallest-first (so we never waste a big spot). */
    public List<SpotType> compatibleSpotTypes() {
        return switch (this) {
            case MOTORCYCLE -> List.of(SpotType.MOTORCYCLE, SpotType.COMPACT, SpotType.LARGE);
            case CAR        -> List.of(SpotType.COMPACT, SpotType.LARGE);
            case BUS        -> List.of(SpotType.LARGE);
        };
    }
}
