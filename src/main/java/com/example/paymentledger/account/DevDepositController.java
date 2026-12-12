package com.example.paymentledger.account;

import com.example.paymentledger.transfer.TransferService;
import com.example.paymentledger.transfer.TransferResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.validation.annotation.Validated;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/dev/accounts")
@Profile("local")
@Validated
public class DevDepositController {
    private final TransferService transfers;

    public DevDepositController(TransferService transfers) {
        this.transfers = transfers;
    }

    @PostMapping("/{id}/deposits")
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResult deposit(Authentication authentication,
                                  @PathVariable UUID id,
                                  @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 128) String key,
                                  @Valid @RequestBody DepositRequest request) {
        return transfers.deposit(authentication.getName(), id, key, request.amountMinor());
    }

    public record DepositRequest(@Positive long amountMinor) {}
}
