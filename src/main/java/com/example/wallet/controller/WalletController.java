package com.example.wallet.controller;

import com.example.wallet.model.Account;
import com.example.wallet.model.DepositRequest;
import com.example.wallet.model.TransferRequest;
import com.example.wallet.model.TransferResult;
import com.example.wallet.service.WalletService;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WalletController {
    private final WalletService wallet;

    public WalletController(WalletService wallet) {
        this.wallet = wallet;
    }

    @GetMapping({"/", "/health"})
    public Map<String, String> status() {
        return Map.of("service", "Wallet API", "status", "UP");
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public Account createAccount() {
        return wallet.createAccount();
    }

    @GetMapping("/accounts/{id}")
    public Account getAccount(@PathVariable UUID id) {
        return wallet.getAccount(id);
    }

    @PostMapping("/accounts/{id}/deposits")
    public Account deposit(@PathVariable UUID id, @Valid @RequestBody DepositRequest request) {
        return wallet.deposit(id, request.amount());
    }

    @PostMapping("/transfers")
    public TransferResult transfer(@Valid @RequestBody TransferRequest request) {
        return wallet.transfer(request.fromAccountId(), request.toAccountId(), request.amount());
    }
}
