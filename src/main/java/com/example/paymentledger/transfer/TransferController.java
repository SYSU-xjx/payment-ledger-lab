package com.example.paymentledger.transfer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/transfers")
@Validated
public class TransferController {
    private final TransferService transfers;

    public TransferController(TransferService transfers) {
        this.transfers = transfers;
    }

    @PostMapping
    public TransferResult transfer(Authentication authentication,
                                   @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 128) String key,
                                   @Valid @RequestBody TransferRequest request) {
        return transfers.transfer(authentication.getName(), key, request.fromAccountId(), request.toAccountId(),
                request.currency(), request.amountMinor(), request.fxQuoteId());
    }

    @GetMapping("/{id}")
    public TransferResult get(Authentication authentication, @PathVariable UUID id) {
        return transfers.get(authentication.getName(), id);
    }

    public record TransferRequest(
            @NotNull UUID fromAccountId,
            @NotNull UUID toAccountId,
            @NotBlank @Pattern(regexp = "HKD|USD|JPY") String currency,
            @Positive long amountMinor,
            UUID fxQuoteId) {}
}
