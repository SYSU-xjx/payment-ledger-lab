package com.example.paymentledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.example.paymentledger.account.Account;
import com.example.paymentledger.account.AccountMapper;
import com.example.paymentledger.account.AccountService;
import com.example.paymentledger.fx.FxQuote;
import com.example.paymentledger.fx.FxQuoteService;
import com.example.paymentledger.fx.FxRateProvider;
import com.example.paymentledger.transfer.IdempotencyConflictException;
import com.example.paymentledger.transfer.LedgerMapper;
import com.example.paymentledger.transfer.TransferResult;
import com.example.paymentledger.transfer.TransferService;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@ActiveProfiles("local")
@Testcontainers
@Sql(scripts = "/db/test-reset.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class TransferIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", postgres::getJdbcUrl);
        properties.add("spring.datasource.username", postgres::getUsername);
        properties.add("spring.datasource.password", postgres::getPassword);
        properties.add("spring.kafka.bootstrap-servers", () -> "localhost:9092");
    }

    @Autowired AccountService accountService;
    @Autowired AccountMapper accountMapper;
    @Autowired TransferService transferService;
    @Autowired LedgerMapper ledgerMapper;
    @Autowired FxQuoteService fxQuoteService;
    @MockitoBean FxRateProvider fxRateProvider;

    private static final String OWNER = "tester";

    @Test
    void sameCurrencyTransferBooksTwoEntriesAndIsIdempotent() {
        Account from = accountService.create("tester", "HKD");
        Account to = accountService.create("tester", "HKD");
        transferService.deposit("tester", from.id(), "deposit-1", 10_000);

        TransferResult first = transferService.transfer("tester", "transfer-1", from.id(), to.id(), "HKD", 2_500, null);
        TransferResult retry = transferService.transfer("tester", "transfer-1", from.id(), to.id(), "HKD", 2_500, null);

        assertEquals("SUCCEEDED", first.status());
        assertEquals(first.id(), retry.id());
        assertEquals(7_500, accountService.get("tester", from.id()).balanceMinor());
        assertEquals(2_500, accountService.get("tester", to.id()).balanceMinor());
        assertEquals(7_500, ledgerMapper.balanceFromLedger(from.id()));
        assertEquals(2, ledgerMapper.list(from.id(), 100, 0).size());
    }

    @Test
    void reusingIdempotencyKeyForDifferentRequestIsRejected() {
        Account from = accountService.create("tester", "USD");
        Account to = accountService.create("tester", "USD");
        transferService.deposit("tester", from.id(), "deposit-2", 100);
        transferService.transfer("tester", "same-key", from.id(), to.id(), "USD", 10, null);

        assertThrows(IdempotencyConflictException.class,
                () -> transferService.transfer("tester", "same-key", from.id(), to.id(), "USD", 11, null));
    }

    @Test
    void customerCannotReadAnotherOwnersAccount() {
        Account account = accountService.create(OWNER, "HKD");
        assertThrows(com.example.paymentledger.account.AccountNotFoundException.class,
                () -> accountService.get("another-user", account.id()));
    }

    @Test
    void fxQuoteIsLockedAndCrossCurrencyTransferBalancesEachCurrency() {
        Account from = accountService.create(OWNER, "HKD");
        Account to = accountService.create(OWNER, "USD");
        transferService.deposit(OWNER, from.id(), "fx-deposit", 10_000);
        when(fxRateProvider.getRate("HKD", "USD"))
                .thenReturn(new FxRateProvider.Rate(new BigDecimal("0.13"), Instant.now(), "test-feed"));

        FxQuote quote = fxQuoteService.quote(OWNER, from.id(), to.id(), 10_000);
        assertEquals(1_300, quote.targetAmountMinor());
        TransferResult result = transferService.transfer(OWNER, "fx-transfer", from.id(), to.id(),
                "HKD", 10_000, quote.id());

        assertEquals("SUCCEEDED", result.status());
        assertEquals("USD", result.targetCurrency());
        assertEquals(1_300, result.targetAmountMinor());
        assertEquals(0, accountService.get(OWNER, from.id()).balanceMinor());
        assertEquals(1_300, accountService.get(OWNER, to.id()).balanceMinor());
        assertEquals(0, ledgerMapper.balanceFromLedger(from.id()));
        assertEquals(1_300, ledgerMapper.balanceFromLedger(to.id()));
        long fxEntries = List.of(from.id(), to.id(),
                        java.util.UUID.fromString("00000000-0000-0000-0000-000000000001"),
                        java.util.UUID.fromString("00000000-0000-0000-0000-000000000002"))
                .stream().flatMap(id -> ledgerMapper.list(id, 100, 0).stream())
                .filter(entry -> result.id().equals(entry.transactionId())).count();
        assertEquals(4, fxEntries);
    }

    @Test
    void staleFxRateCannotBeUsedToCreateQuote() {
        Account from = accountService.create(OWNER, "HKD");
        Account to = accountService.create(OWNER, "USD");
        when(fxRateProvider.getRate("HKD", "USD"))
                .thenReturn(new FxRateProvider.Rate(new BigDecimal("0.13"),
                        Instant.now().minusSeconds(301), "test-feed"));

        assertThrows(com.example.paymentledger.fx.FxProviderUnavailableException.class,
                () -> fxQuoteService.quote(OWNER, from.id(), to.id(), 1_000));
    }

    @Test
    void concurrentRetriesWithOneKeyCreateOneTransfer() throws Exception {
        Account from = accountService.create("tester", "HKD");
        Account to = accountService.create("tester", "HKD");
        transferService.deposit("tester", from.id(), "deposit-retry", 100);
        CountDownLatch start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Future<TransferResult> one = pool.submit(() -> {
                start.await();
                return transferService.transfer("tester", "same-concurrent-key", from.id(), to.id(), "HKD", 25, null);
            });
            Future<TransferResult> two = pool.submit(() -> {
                start.await();
                return transferService.transfer("tester", "same-concurrent-key", from.id(), to.id(), "HKD", 25, null);
            });
            start.countDown();
            TransferResult first = one.get();
            TransferResult second = two.get();
            assertEquals(first.id(), second.id());
        } finally {
            pool.shutdownNow();
        }
        assertEquals(75, accountService.get("tester", from.id()).balanceMinor());
        assertEquals(25, accountService.get("tester", to.id()).balanceMinor());
        assertEquals(2, ledgerMapper.list(from.id(), 100, 0).size());
    }

    @Test
    void concurrentTransfersCannotOverspend() throws Exception {
        Account from = accountService.create("tester", "JPY");
        Account toOne = accountService.create("tester", "JPY");
        Account toTwo = accountService.create("tester", "JPY");
        transferService.deposit("tester", from.id(), "deposit-concurrent", 100);
        CountDownLatch start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Future<TransferResult> one = pool.submit(() -> {
                start.await();
                return transferService.transfer("tester", "concurrent-1", from.id(), toOne.id(), "JPY", 80, null);
            });
            Future<TransferResult> two = pool.submit(() -> {
                start.await();
                return transferService.transfer("tester", "concurrent-2", from.id(), toTwo.id(), "JPY", 80, null);
            });
            start.countDown();
            List<TransferResult> results = List.of(one.get(), two.get());
            assertEquals(1, results.stream().filter(result -> "SUCCEEDED".equals(result.status())).count());
            assertEquals(1, results.stream().filter(result -> "INSUFFICIENT_FUNDS".equals(result.failureCode())).count());
        } finally {
            pool.shutdownNow();
        }

        assertEquals(20, accountService.get("tester", from.id()).balanceMinor());
        assertEquals(80, accountService.get("tester", toOne.id()).balanceMinor()
                + accountService.get("tester", toTwo.id()).balanceMinor());
    }

    @Test
    void databaseFailureRollsBackEarlierBalanceChangesAndLedgerEntries() {
        Account from = accountService.create("tester", "USD");
        Account to = accountService.create("tester", "USD");
        transferService.deposit("tester", from.id(), "deposit-small", 100);
        accountMapper.adjustBalance(to.id(), Long.MAX_VALUE - 5); // Inject a boundary condition to fail after the debit.
        int entriesBefore = ledgerMapper.list(from.id(), 100, 0).size();

        assertThrows(RuntimeException.class,
                () -> transferService.transfer("tester", "overflow-transfer", from.id(), to.id(), "USD", 10, null));

        assertEquals(100, accountService.get("tester", from.id()).balanceMinor());
        assertEquals(Long.MAX_VALUE - 5, accountService.get("tester", to.id()).balanceMinor());
        assertEquals(entriesBefore, ledgerMapper.list(from.id(), 100, 0).size());
    }
}
