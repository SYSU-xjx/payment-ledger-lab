package com.example.paymentledger.fx;

import com.example.paymentledger.account.Account;
import com.example.paymentledger.account.AccountMapper;
import com.example.paymentledger.account.AccountNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class FxQuoteService {
    private static final Map<String, Integer> MINOR_UNIT_SCALE = Map.of("HKD", 2, "USD", 2, "JPY", 0);
    private final AccountMapper accounts;
    private final FxQuoteMapper quotes;
    private final FxRateProvider provider;
    private final Duration ttl;
    private final Duration maxRateAge;
    private final Clock clock = Clock.systemUTC();

    public FxQuoteService(AccountMapper accounts, FxQuoteMapper quotes, FxRateProvider provider,
                          @Value("${app.fx.quote-ttl:30s}") Duration ttl,
                          @Value("${app.fx.max-rate-age:5m}") Duration maxRateAge) {
        this.accounts = accounts;
        this.quotes = quotes;
        this.provider = provider;
        this.ttl = ttl;
        this.maxRateAge = maxRateAge;
    }

    public FxQuote quote(String ownerId, UUID fromId, UUID toId, long sourceAmountMinor) {
        if (fromId.equals(toId)) throw new IllegalArgumentException("Source and destination accounts must differ");
        if (sourceAmountMinor <= 0) throw new IllegalArgumentException("Amount must be positive");
        Account from = accounts.findCustomer(fromId, ownerId);
        Account to = accounts.findCustomer(toId, ownerId);
        if (from == null) throw new AccountNotFoundException(fromId);
        if (to == null) throw new AccountNotFoundException(toId);
        if (from.currency().equals(to.currency())) throw new IllegalArgumentException("FX quote requires different currencies");

        FxRateProvider.Rate rate = provider.getRate(from.currency(), to.currency());
        OffsetDateTime fetchedAt = rate.fetchedAt() == null
                ? null : rate.fetchedAt().atOffset(ZoneOffset.UTC);
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (fetchedAt == null || fetchedAt.isAfter(now) || fetchedAt.isBefore(now.minus(maxRateAge))) {
            throw new FxProviderUnavailableException("FX provider returned a stale or invalid rate");
        }
        BigDecimal lockedRate = rate.value().setScale(12, RoundingMode.HALF_EVEN);
        int sourceScale = scale(from.currency());
        int targetScale = scale(to.currency());
        long targetAmountMinor;
        try {
            targetAmountMinor = BigDecimal.valueOf(sourceAmountMinor, sourceScale).multiply(lockedRate)
                    .movePointRight(targetScale).setScale(0, RoundingMode.HALF_EVEN).longValueExact();
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Converted amount is outside the supported range", exception);
        }
        if (targetAmountMinor <= 0) throw new IllegalArgumentException("Converted amount rounds to zero");

        return quotes.create(UUID.randomUUID(), ownerId, fromId, toId, from.currency(), to.currency(),
                sourceAmountMinor, targetAmountMinor, lockedRate, rate.provider(),
                fetchedAt, now.plus(ttl));
    }

    static int scale(String currency) {
        Integer scale = MINOR_UNIT_SCALE.get(currency);
        if (scale == null) throw new IllegalArgumentException("Unsupported currency: " + currency);
        return scale;
    }
}
