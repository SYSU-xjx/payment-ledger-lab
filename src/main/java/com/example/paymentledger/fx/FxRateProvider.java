package com.example.paymentledger.fx;

import java.math.BigDecimal;
import java.time.Instant;

public interface FxRateProvider {
    Rate getRate(String baseCurrency, String quoteCurrency);

    record Rate(BigDecimal value, Instant fetchedAt, String provider) {}
}
