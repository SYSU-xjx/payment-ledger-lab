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
    public Account create(String currency) {
        return accounts.create(UUID.randomUUID(), currency);
    }

    @Transactional(readOnly = true)
    public Account get(UUID id) {
        Account account = accounts.findCustomer(id);
        if (account == null) throw new AccountNotFoundException(id);
        return account;
    }
}
