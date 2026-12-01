package com.example.wallet.model;

public record TransferResult(Account from, Account to, long amount) {}
