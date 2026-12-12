package com.example.paymentledger.fx;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/fx/quotes")
public class FxQuoteController {
    private final FxQuoteService quotes;

    public FxQuoteController(FxQuoteService quotes) {
        this.quotes = quotes;
    }

    @PostMapping
    public FxQuote create(Authentication authentication, @Valid @RequestBody QuoteRequest request) {
        return quotes.quote(authentication.getName(), request.fromAccountId(), request.toAccountId(),
                request.sourceAmountMinor());
    }

    public record QuoteRequest(@NotNull UUID fromAccountId, @NotNull UUID toAccountId,
                               @Positive long sourceAmountMinor) {}
}
