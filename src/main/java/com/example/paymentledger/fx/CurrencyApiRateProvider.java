package com.example.paymentledger.fx;

import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import java.time.Duration;
import com.fasterxml.jackson.annotation.JsonProperty;

@Component
public class CurrencyApiRateProvider implements FxRateProvider {
    private final RestClient client;
    private final String apiKey;

    public CurrencyApiRateProvider(RestClient.Builder builder,
                                   @Value("${app.fx.base-url}") String baseUrl,
                                   @Value("${app.fx.api-key:}") String apiKey) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.client = builder.baseUrl(baseUrl).requestFactory(requestFactory).build();
        this.apiKey = apiKey;
    }

    @Override
    public Rate getRate(String baseCurrency, String quoteCurrency) {
        if (apiKey.isBlank()) throw new FxProviderUnavailableException("FX_API_KEY is not configured");
        try {
            var body = client.get()
                    .uri(uri -> uri.path("/latest").queryParam("apikey", apiKey)
                            .queryParam("base_currency", baseCurrency)
                            .queryParam("currencies", quoteCurrency).build())
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, response) -> {
                        throw new FxProviderUnavailableException("FX provider returned HTTP "
                                + response.getStatusCode().value());
                    })
                    .body(CurrencyApiResponse.class);
            if (body == null || body.data() == null || body.data().get(quoteCurrency) == null
                    || body.data().get(quoteCurrency).value() == null
                    || body.data().get(quoteCurrency).value().signum() <= 0) {
                throw new FxProviderUnavailableException("FX provider returned no positive rate");
            }
            Instant fetchedAt = body.meta() != null && body.meta().lastUpdatedAt() != null
                    ? body.meta().lastUpdatedAt() : Instant.now();
            return new Rate(body.data().get(quoteCurrency).value(), fetchedAt, "currencyapi");
        } catch (FxProviderUnavailableException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw new FxProviderUnavailableException("FX provider request failed", exception);
        }
    }

    public record CurrencyApiResponse(Meta meta, java.util.Map<String, Data> data) {}
    public record Meta(@JsonProperty("last_updated_at") Instant lastUpdatedAt) {}
    public record Data(String code, BigDecimal value) {}
}
