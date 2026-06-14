package com.example.parking.fee;

import com.example.parking.domain.RateCard;

import java.math.BigDecimal;
import java.time.Instant;

public interface FeeStrategy {

    BigDecimal calculate(Instant entry, Instant exit, RateCard rate);
}
