package com.example.parking.fee;

import com.example.parking.domain.RateCard;
import com.example.parking.domain.VehicleType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

class HourlyCappedFeeStrategyTest {

    private final HourlyCappedFeeStrategy strategy = new HourlyCappedFeeStrategy();

    private RateCard carRate() {
        RateCard rate = new RateCard();
        rate.setVehicleType(VehicleType.CAR);
        rate.setGraceMinutes(15);
        rate.setHourlyRate(new BigDecimal("40.00"));
        rate.setDailyMax(new BigDecimal("300.00"));
        return rate;
    }

    @Test
    void withinGracePeriod_isFree() {
        RateCard rate = carRate();
        Instant entry = Instant.now();
        Instant exit = entry.plus(10, ChronoUnit.MINUTES);

        assertThat(strategy.calculate(entry, exit, rate)).isEqualByComparingTo("0");
    }

    @Test
    void exactlyAtGracePeriod_isFree() {
        RateCard rate = carRate();
        Instant entry = Instant.now();
        Instant exit = entry.plus(15, ChronoUnit.MINUTES);

        assertThat(strategy.calculate(entry, exit, rate)).isEqualByComparingTo("0");
    }

    @Test
    void justOverGracePeriod_chargesOneHour() {
        RateCard rate = carRate();
        Instant entry = Instant.now();
        Instant exit = entry.plus(16, ChronoUnit.MINUTES);

        assertThat(strategy.calculate(entry, exit, rate)).isEqualByComparingTo("40.00");
    }

    @Test
    void sixtyOneMinutes_roundsUpToTwoHours() {
        RateCard rate = carRate();
        Instant entry = Instant.now();
        Instant exit = entry.plus(61, ChronoUnit.MINUTES);

        assertThat(strategy.calculate(entry, exit, rate)).isEqualByComparingTo("80.00");
    }

    @Test
    void oneDayStay_isCappedAtDailyMax() {
        RateCard rate = carRate();
        Instant entry = Instant.now();
        Instant exit = entry.plus(24, ChronoUnit.HOURS);

        assertThat(strategy.calculate(entry, exit, rate)).isEqualByComparingTo("300.00");
    }

    @Test
    void overOneDay_capsScaleByNumberOfDays() {
        RateCard rate = carRate();
        Instant entry = Instant.now();
        Instant exit = entry.plus(25, ChronoUnit.HOURS);

        // 25h -> 25 hourly charges (1000) vs 2-day cap (600) -> capped at 600
        assertThat(strategy.calculate(entry, exit, rate)).isEqualByComparingTo("600.00");
    }
}
