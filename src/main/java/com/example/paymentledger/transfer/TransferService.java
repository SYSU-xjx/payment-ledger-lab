package com.example.paymentledger.transfer;

import com.example.paymentledger.account.Account;
import com.example.paymentledger.account.AccountMapper;
import com.example.paymentledger.account.AccountNotFoundException;
import com.example.paymentledger.fx.FxQuote;
import com.example.paymentledger.fx.FxQuoteMapper;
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
    private final FxQuoteMapper quotes;

    public TransferService(AccountMapper accounts, TransferMapper transfers, LedgerMapper ledger, FxQuoteMapper quotes) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.ledger = ledger;
        this.quotes = quotes;
    }

    @Transactional
    public TransferResult transfer(String ownerId, String key, UUID fromId, UUID toId,
                                   String currency, long amount, UUID quoteId) {
        validateDistinctAccounts(fromId, toId);
        if (amount <= 0) throw new IllegalArgumentException("Amount must be positive");
        FxQuote quote = null;
        List<Account> locked;
        if (quoteId == null) {
            locked = accounts.lockCustomersInIdOrder(fromId, toId, ownerId);
            if (locked.size() != 2) throw new AccountNotFoundException(locked.size() == 1
                    ? (locked.get(0).id().equals(fromId) ? toId : fromId) : fromId);
        } else {
            quote = quotes.lock(quoteId, ownerId);
            if (quote == null) throw new IllegalArgumentException("FX quote not found");
            UUID sourceSystem = systemAccount(quote.sourceCurrency());
            UUID targetSystem = systemAccount(quote.targetCurrency());
            locked = accounts.lockFxAccountsInIdOrder(fromId, toId, sourceSystem, targetSystem);
            if (locked.size() != 4) throw new AccountNotFoundException(locked.size() < 1 ? fromId : toId);
        }
        Account from = find(locked, fromId);
        Account to = find(locked, toId);
        String targetCurrency = quote == null ? currency : quote.targetCurrency();
        long targetAmount = quote == null ? amount : quote.targetAmountMinor();
        String type = quote == null ? "TRANSFER" : "FX_TRANSFER";
        String hash = requestHash(type, fromId, toId, currency, amount, quoteId);
        TransferMapper.TransferRecord reservation = reserve(ownerId, type, fromId, toId, currency, amount,
                targetCurrency, targetAmount, quoteId, key, hash);
        if (!"PENDING".equals(reservation.status())) return reservation.result();

        if (quote == null && (!from.currency().equals(currency) || !to.currency().equals(currency))) {
            return fail(reservation.id(), ownerId, "CURRENCY_MISMATCH");
        }
        if (quote != null && (!quote.fromAccountId().equals(fromId) || !quote.toAccountId().equals(toId)
                || !quote.sourceCurrency().equals(from.currency()) || !quote.targetCurrency().equals(to.currency())
                || quote.sourceAmountMinor() != amount || !currency.equals(quote.sourceCurrency()))) {
            return fail(reservation.id(), ownerId, "QUOTE_MISMATCH");
        }
        if (quote != null && (quote.usedAt() != null || !quote.expiresAt().isAfter(java.time.OffsetDateTime.now()))) {
            return fail(reservation.id(), ownerId, "QUOTE_EXPIRED_OR_USED");
        }
        if (from.balanceMinor() < amount) return fail(reservation.id(), ownerId, "INSUFFICIENT_FUNDS");

        accounts.adjustBalance(fromId, -amount);
        if (quote == null) {
            accounts.adjustBalance(toId, amount);
            ledger.add(reservation.id(), fromId, currency, -amount);
            ledger.add(reservation.id(), toId, currency, amount);
        } else {
            UUID sourceSystem = systemAccount(quote.sourceCurrency());
            UUID targetSystem = systemAccount(quote.targetCurrency());
            accounts.adjustBalance(sourceSystem, amount);
            accounts.adjustBalance(targetSystem, -targetAmount);
            accounts.adjustBalance(toId, targetAmount);
            ledger.add(reservation.id(), fromId, currency, -amount);
            ledger.add(reservation.id(), sourceSystem, currency, amount);
            ledger.add(reservation.id(), targetSystem, targetCurrency, -targetAmount);
            ledger.add(reservation.id(), toId, targetCurrency, targetAmount);
            quotes.markUsed(quoteId);
        }
        transfers.finish(reservation.id(), "SUCCEEDED", null);
        return transfers.findById(reservation.id(), ownerId).result();
    }

    @Transactional
    public TransferResult deposit(String ownerId, UUID toId, String key, long amount) {
        if (amount <= 0) throw new IllegalArgumentException("Amount must be positive");
        Account existing = accounts.findCustomer(toId, ownerId);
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
        String hash = requestHash("DEPOSIT", fromId, toId, customer.currency(), amount, null);
        TransferMapper.TransferRecord reservation = reserve(ownerId, "DEPOSIT", fromId, toId,
                customer.currency(), amount, customer.currency(), amount, null, key, hash);
        if (!"PENDING".equals(reservation.status())) return reservation.result();

        accounts.adjustBalance(fromId, -amount);
        accounts.adjustBalance(toId, amount);
        ledger.add(reservation.id(), fromId, customer.currency(), -amount);
        ledger.add(reservation.id(), toId, customer.currency(), amount);
        transfers.finish(reservation.id(), "SUCCEEDED", null);
        return transfers.findById(reservation.id(), ownerId).result();
    }

    @Transactional(readOnly = true)
    public TransferResult get(String ownerId, UUID id) {
        TransferMapper.TransferRecord transfer = transfers.findById(id, ownerId);
        if (transfer == null) throw new TransferNotFoundException(id);
        return transfer.result();
    }

    @Transactional(readOnly = true)
    public List<LedgerMapper.LedgerEntry> ledger(String ownerId, UUID accountId, int limit, int offset) {
        if (accounts.findCustomer(accountId, ownerId) == null) throw new AccountNotFoundException(accountId);
        return ledger.list(accountId, limit, offset);
    }

    private TransferMapper.TransferRecord reserve(String ownerId, String type, UUID from, UUID to,
                                                   String currency, long amount, String targetCurrency,
                                                   long targetAmount, UUID quoteId, String key, String hash) {
        TransferMapper.TransferRecord created = transfers.reserve(UUID.randomUUID(), type, from, to,
                currency, amount, targetCurrency, targetAmount, quoteId, ownerId, key, hash);
        if (created != null) return created;
        TransferMapper.TransferRecord existing = transfers.findByKey(ownerId, key);
        if (!existing.requestHash().equals(hash)) throw new IdempotencyConflictException();
        return existing;
    }

    private TransferResult fail(UUID id, String callerId, String code) {
        transfers.finish(id, "FAILED", code);
        return transfers.findById(id, callerId).result();
    }

    private static void validateDistinctAccounts(UUID from, UUID to) {
        if (from.equals(to)) throw new IllegalArgumentException("Source and destination accounts must differ");
    }

    private static Account find(List<Account> accounts, UUID id) {
        return accounts.stream().filter(account -> account.id().equals(id)).findFirst()
                .orElseThrow(() -> new AccountNotFoundException(id));
    }

    private static UUID systemAccount(String currency) {
        UUID id = SYSTEM_ACCOUNTS.get(currency);
        if (id == null) throw new IllegalArgumentException("Unsupported currency: " + currency);
        return id;
    }

    private static String requestHash(String type, UUID from, UUID to, String currency, long amount, UUID quoteId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    (type + "|" + from + "|" + to + "|" + currency + "|" + amount + "|" + quoteId)
                            .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
