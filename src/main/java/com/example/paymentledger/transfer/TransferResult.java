package com.example.paymentledger.transfer;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TransferResult(UUID id, String type, UUID fromAccountId, UUID toAccountId,
                             String currency, long amountMinor, String targetCurrency,
                             long targetAmountMinor, UUID fxQuoteId, String status,
                             String failureCode, OffsetDateTime createdAt) {}
