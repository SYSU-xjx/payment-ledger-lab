package com.example.paymentledger.transfer;

import com.example.paymentledger.account.Account;
import com.example.paymentledger.account.AccountMapper;
import com.example.paymentledger.account.AccountNotFoundException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {
    private static final Map<String, UUID> SYSTEM_ACCOUNTS = Map.of(
            "HKD", UUID.fromString("00000000-0000-0000-0000-000000000001"),
            "USD", UUID.fromString("00000000-0000-0000-0000-000000000002"),
            "JPY", UUID.fromString("00000000-0000-0000-0000-000000000003"));

    private final AccountMapper accounts;
    private final TransferMapper transfers;
    private final LedgerMapper ledger;

    public TransferService(AccountMapper accounts, TransferMapper transfers, LedgerMapper ledger) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.ledger = ledger;
    }

    @Transactional
    public TransferResult transfer(String key, UUID fromId, UUID toId, String currency, long amount) {
        validateDistinctAccounts(fromId, toId);
        List<Account> locked = accounts.lockCustomersInIdOrder(fromId, toId);
        if (locked.size() != 2) throw new AccountNotFoundException(locked.size() == 1
                ? (locked.get(0).id().equals(fromId) ? toId : fromId) : fromId);
        Account from = find(locked, fromId);
        Account to = find(locked, toId);
        String hash = requestHash("TRANSFER", fromId, toId, currency, amount);
        TransferMapper.TransferRecord reservation = reserve("TRANSFER", fromId, toId, currency, amount, key, hash);
        if (!"PENDING".equals(reservation.status())) return reservation.result();

        if (!from.currency().equals(currency) || !to.currency().equals(currency)) {
            return fail(reservation.id(), "CURRENCY_MISMATCH");
        }
        if (from.balanceMinor() < amount) return fail(reservation.id(), "INSUFFICIENT_FUNDS");

        accounts.adjustBalance(fromId, -amount);
        accounts.adjustBalance(toId, amount);
        ledger.add(reservation.id(), fromId, currency, -amount);
        ledger.add(reservation.id(), toId, currency, amount);
        transfers.finish(reservation.id(), "SUCCEEDED", null);
        return transfers.findById(reservation.id()).result();
    }

    @Transactional
    public TransferResult deposit(UUID toId, String key, long amount) {
        Account existing = accounts.findCustomer(toId);
        if (existing == null) throw new AccountNotFoundException(toId);
        UUID fromId = SYSTEM_ACCOUNTS.get(existing.currency());
        List<Account> locked = accounts.lockAccountsInIdOrder(fromId, toId);
        if (locked.size() != 2) throw new AccountNotFoundException(toId);
        Account system = find(locked, fromId);
        Account customer = find(locked, toId);
        if (!"SYSTEM".equals(system.accountType()) || !"CUSTOMER".equals(customer.accountType())
                || !system.currency().equals(customer.currency())) {
            throw new IllegalStateException("Invalid development deposit accounts");
        }
        String hash = requestHash("DEPOSIT", fromId, toId, customer.currency(), amount);
        TransferMapper.TransferRecord reservation = reserve("DEPOSIT", fromId, toId,
                customer.currency(), amount, key, hash);
        if (!"PENDING".equals(reservation.status())) return reservation.result();

        accounts.adjustBalance(fromId, -amount);
        accounts.adjustBalance(toId, amount);
        ledger.add(reservation.id(), fromId, customer.currency(), -amount);
        ledger.add(reservation.id(), toId, customer.currency(), amount);
        transfers.finish(reservation.id(), "SUCCEEDED", null);
        return transfers.findById(reservation.id()).result();
    }

    @Transactional(readOnly = true)
    public TransferResult get(UUID id) {
        TransferMapper.TransferRecord transfer = transfers.findById(id);
        if (transfer == null) throw new TransferNotFoundException(id);
        return transfer.result();
    }

    @Transactional(readOnly = true)
    public List<LedgerMapper.LedgerEntry> ledger(UUID accountId, int limit, int offset) {
        if (accounts.findCustomer(accountId) == null) throw new AccountNotFoundException(accountId);
        return ledger.list(accountId, limit, offset);
    }

    private TransferMapper.TransferRecord reserve(String type, UUID from, UUID to, String currency,
                                                   long amount, String key, String hash) {
        TransferMapper.TransferRecord created = transfers.reserve(UUID.randomUUID(), type, from, to,
                currency, amount, key, hash);
        if (created != null) return created;
        TransferMapper.TransferRecord existing = transfers.findByKey(key);
        if (!existing.requestHash().equals(hash)) throw new IdempotencyConflictException();
        return existing;
    }

    private TransferResult fail(UUID id, String code) {
        transfers.finish(id, "FAILED", code);
        return transfers.findById(id).result();
    }

    private static void validateDistinctAccounts(UUID from, UUID to) {
        if (from.equals(to)) throw new IllegalArgumentException("Source and destination accounts must differ");
    }

    private static Account find(List<Account> accounts, UUID id) {
        return accounts.stream().filter(account -> account.id().equals(id)).findFirst()
                .orElseThrow(() -> new AccountNotFoundException(id));
    }

    private static String requestHash(String type, UUID from, UUID to, String currency, long amount) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    (type + "|" + from + "|" + to + "|" + currency + "|" + amount)
                            .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
