package com.example.wallet.service;

import com.example.wallet.WalletException;
import com.example.wallet.model.Account;
import com.example.wallet.model.TransferResult;
import com.example.wallet.repository.AccountRepository;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.example.wallet.model.Account.MAX_BALANCE;

@Service
public class WalletService {
    private final AccountRepository accounts;

    public WalletService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Transactional
    public Account createAccount() {
        return accounts.create();
    }

    public Account getAccount(UUID id) {
        validateId(id);
        return accounts.find(id);
    }

    @Transactional
    public Account deposit(UUID id, long amount) {
        validateId(id);
        validateAmount(amount);
        Account account = accounts.lock(id);
        checkCapacity(account.balance(), amount);
        Account updated = new Account(id, account.balance() + amount);
        accounts.setBalance(updated.id(), updated.balance());
        return updated;
    }

    @Transactional
    public TransferResult transfer(UUID fromAccountId, UUID toAccountId, long amount) {
        validateId(fromAccountId);
        validateId(toAccountId);
        validateAmount(amount);
        if (fromAccountId.equals(toAccountId)) {
            throw new WalletException(HttpStatus.BAD_REQUEST, "SAME_ACCOUNT", "Source and destination must differ.");
        }

        // Every transfer acquires locks in the same order to avoid opposite-direction deadlocks.
        boolean lockSourceFirst = fromAccountId.compareTo(toAccountId) < 0;
        Account first = accounts.lock(lockSourceFirst ? fromAccountId : toAccountId);
        Account second = accounts.lock(lockSourceFirst ? toAccountId : fromAccountId);
        Account from = lockSourceFirst ? first : second;
        Account to = lockSourceFirst ? second : first;

        if (from.balance() < amount) {
            throw new WalletException(HttpStatus.CONFLICT, "INSUFFICIENT_FUNDS", "Source account has insufficient funds.");
        }
        checkCapacity(to.balance(), amount);
        Account debited = new Account(fromAccountId, from.balance() - amount);
        Account credited = new Account(toAccountId, to.balance() + amount);
        accounts.setBalance(debited.id(), debited.balance());
        accounts.setBalance(credited.id(), credited.balance());
        return new TransferResult(debited, credited, amount);
    }

    private void validateId(UUID id) {
        if (id == null) {
            throw new WalletException(HttpStatus.BAD_REQUEST, "INVALID_ACCOUNT", "Account ID is required.");
        }
    }

    private void validateAmount(long amount) {
        if (amount <= 0 || amount > MAX_BALANCE) {
            throw new WalletException(HttpStatus.BAD_REQUEST, "INVALID_AMOUNT", "Amount must be a positive safe integer in paise.");
        }
    }

    private void checkCapacity(long balance, long amount) {
        if (amount > MAX_BALANCE - balance) {
            throw new WalletException(HttpStatus.CONFLICT, "BALANCE_LIMIT", "Resulting balance exceeds the safe integer limit.");
        }
    }
}
