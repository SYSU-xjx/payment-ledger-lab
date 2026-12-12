package com.example.paymentledger.account;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final AccountMapper accounts;

    public AccountService(AccountMapper accounts) {
        this.accounts = accounts;
    }

    @Transactional
    public Account create(String ownerId, String currency) {
        return accounts.create(UUID.randomUUID(), ownerId, currency);
    }

    @Transactional(readOnly = true)
    public Account get(String ownerId, UUID id) {
        Account account = accounts.findCustomer(id, ownerId);
        if (account == null) throw new AccountNotFoundException(id);
        return account;
    }
}
