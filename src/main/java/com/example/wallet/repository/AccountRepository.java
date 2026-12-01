package com.example.wallet.repository;

import com.example.wallet.WalletException;
import com.example.wallet.model.Account;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {
    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Account create() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO accounts (id, balance) VALUES (?, 0)", id.toString());
        return new Account(id, 0);
    }

    public Account find(UUID id) {
        return query(id, false);
    }

    public Account lock(UUID id) {
        return query(id, true);
    }

    private Account query(UUID id, boolean lock) {
        var accounts = jdbc.query(
                "SELECT id, balance FROM accounts WHERE id = ?" + (lock ? " FOR UPDATE" : ""),
                (row, index) -> new Account(UUID.fromString(row.getString("id")), row.getLong("balance")),
                id.toString());
        if (accounts.isEmpty()) {
            throw new WalletException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found.");
        }
        return accounts.getFirst();
    }

    public void setBalance(UUID id, long balance) {
        jdbc.update("UPDATE accounts SET balance = ? WHERE id = ?", balance, id.toString());
    }
}
