package com.example.paymentledger.account;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Account(UUID id, String ownerId, String currency, String accountType,
                      long balanceMinor, OffsetDateTime createdAt) {}
