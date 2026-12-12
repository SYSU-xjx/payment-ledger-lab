package com.example.paymentledger.account;

import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/accounts")
@Validated
public class AccountController {
    private final AccountService service;

    public AccountController(AccountService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Account create(Authentication authentication, @Valid @RequestBody CreateAccountRequest request) {
        return service.create(authentication.getName(), request.currency());
    }

    @GetMapping("/{id}")
    public Account get(Authentication authentication, @PathVariable UUID id) {
        return service.get(authentication.getName(), id);
    }

    public record CreateAccountRequest(
            @NotBlank @Pattern(regexp = "HKD|USD|JPY", message = "currency must be HKD, USD, or JPY") String currency) {}
}
