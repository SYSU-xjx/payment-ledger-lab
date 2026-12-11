package com.example.paymentledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.paymentledger.account.Account;
import com.example.paymentledger.account.AccountMapper;
import com.example.paymentledger.account.AccountService;
import com.example.paymentledger.transfer.IdempotencyConflictException;
import com.example.paymentledger.transfer.LedgerMapper;
import com.example.paymentledger.transfer.TransferResult;
import com.example.paymentledger.transfer.TransferService;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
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

    @Test
    void sameCurrencyTransferBooksTwoEntriesAndIsIdempotent() {
        Account from = accountService.create("HKD");
        Account to = accountService.create("HKD");
        transferService.deposit(from.id(), "deposit-1", 10_000);

        TransferResult first = transferService.transfer("transfer-1", from.id(), to.id(), "HKD", 2_500);
        TransferResult retry = transferService.transfer("transfer-1", from.id(), to.id(), "HKD", 2_500);

        assertEquals("SUCCEEDED", first.status());
        assertEquals(first.id(), retry.id());
        assertEquals(7_500, accountService.get(from.id()).balanceMinor());
        assertEquals(2_500, accountService.get(to.id()).balanceMinor());
        assertEquals(7_500, ledgerMapper.balanceFromLedger(from.id()));
        assertEquals(2, ledgerMapper.list(from.id(), 100, 0).size());
    }

    @Test
    void reusingIdempotencyKeyForDifferentRequestIsRejected() {
        Account from = accountService.create("USD");
        Account to = accountService.create("USD");
        transferService.deposit(from.id(), "deposit-2", 100);
        transferService.transfer("same-key", from.id(), to.id(), "USD", 10);

        assertThrows(IdempotencyConflictException.class,
                () -> transferService.transfer("same-key", from.id(), to.id(), "USD", 11));
    }

    @Test
    void concurrentRetriesWithOneKeyCreateOneTransfer() throws Exception {
        Account from = accountService.create("HKD");
        Account to = accountService.create("HKD");
        transferService.deposit(from.id(), "deposit-retry", 100);
        CountDownLatch start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Future<TransferResult> one = pool.submit(() -> {
                start.await();
                return transferService.transfer("same-concurrent-key", from.id(), to.id(), "HKD", 25);
            });
            Future<TransferResult> two = pool.submit(() -> {
                start.await();
                return transferService.transfer("same-concurrent-key", from.id(), to.id(), "HKD", 25);
            });
            start.countDown();
            TransferResult first = one.get();
            TransferResult second = two.get();
            assertEquals(first.id(), second.id());
        } finally {
            pool.shutdownNow();
        }
        assertEquals(75, accountService.get(from.id()).balanceMinor());
        assertEquals(25, accountService.get(to.id()).balanceMinor());
        assertEquals(2, ledgerMapper.list(from.id(), 100, 0).size());
    }

    @Test
    void concurrentTransfersCannotOverspend() throws Exception {
        Account from = accountService.create("JPY");
        Account toOne = accountService.create("JPY");
        Account toTwo = accountService.create("JPY");
        transferService.deposit(from.id(), "deposit-concurrent", 100);
        CountDownLatch start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Future<TransferResult> one = pool.submit(() -> {
                start.await();
                return transferService.transfer("concurrent-1", from.id(), toOne.id(), "JPY", 80);
            });
            Future<TransferResult> two = pool.submit(() -> {
                start.await();
                return transferService.transfer("concurrent-2", from.id(), toTwo.id(), "JPY", 80);
            });
            start.countDown();
            List<TransferResult> results = List.of(one.get(), two.get());
            assertEquals(1, results.stream().filter(result -> "SUCCEEDED".equals(result.status())).count());
            assertEquals(1, results.stream().filter(result -> "INSUFFICIENT_FUNDS".equals(result.failureCode())).count());
        } finally {
            pool.shutdownNow();
        }

        assertEquals(20, accountService.get(from.id()).balanceMinor());
        assertEquals(80, accountService.get(toOne.id()).balanceMinor()
                + accountService.get(toTwo.id()).balanceMinor());
    }

    @Test
    void databaseFailureRollsBackEarlierBalanceChangesAndLedgerEntries() {
        Account from = accountService.create("USD");
        Account to = accountService.create("USD");
        transferService.deposit(from.id(), "deposit-small", 100);
        accountMapper.adjustBalance(to.id(), Long.MAX_VALUE - 5); // Inject a boundary condition to fail after the debit.
        int entriesBefore = ledgerMapper.list(from.id(), 100, 0).size();

        assertThrows(RuntimeException.class,
                () -> transferService.transfer("overflow-transfer", from.id(), to.id(), "USD", 10));

        assertEquals(100, accountService.get(from.id()).balanceMinor());
        assertEquals(Long.MAX_VALUE - 5, accountService.get(to.id()).balanceMinor());
        assertEquals(entriesBefore, ledgerMapper.list(from.id(), 100, 0).size());
    }
}
