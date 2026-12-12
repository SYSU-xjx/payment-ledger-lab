package com.example.paymentledger.transfer;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/accounts/{accountId}/ledger")
@Validated
public class LedgerController {
    private final TransferService transfers;

    public LedgerController(TransferService transfers) {
        this.transfers = transfers;
    }

    @GetMapping
    public List<LedgerMapper.LedgerEntry> list(
            Authentication authentication,
            @PathVariable UUID accountId,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit,
            @RequestParam(defaultValue = "0") @Min(0) int offset) {
        return transfers.ledger(authentication.getName(), accountId, limit, offset);
    }
}
