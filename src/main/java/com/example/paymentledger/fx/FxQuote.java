package com.example.paymentledger.fx;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record FxQuote(UUID id, String ownerId, UUID fromAccountId, UUID toAccountId,
                      String sourceCurrency, String targetCurrency, long sourceAmountMinor,
                      long targetAmountMinor, BigDecimal rate, String provider,
                      OffsetDateTime fetchedAt, OffsetDateTime createdAt, OffsetDateTime expiresAt,
                      OffsetDateTime usedAt) {}
