package com.example.parking.fee;

import com.example.parking.domain.RateCard;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

@Component
public class HourlyCappedFeeStrategy implements FeeStrategy {

    @Override
    public BigDecimal calculate(Instant entry, Instant exit, RateCard rate) {
        long minutes = Duration.between(entry, exit).toMinutes();
        if (minutes <= rate.getGraceMinutes()) {
            return BigDecimal.ZERO;
        }

        long hours = (long) Math.ceil(minutes / 60.0);
        BigDecimal fee = rate.getHourlyRate().multiply(BigDecimal.valueOf(hours));

        long days = (long) Math.ceil(hours / 24.0);
        BigDecimal cap = rate.getDailyMax().multiply(BigDecimal.valueOf(days));

        return fee.min(cap).setScale(2, RoundingMode.HALF_UP);
    }
}
