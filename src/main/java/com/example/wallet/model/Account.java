package com.example.wallet.model;

import java.util.UUID;

public record Account(UUID id, long balance, String currency, String unit) {
    // JSON clients must be able to represent every balance exactly.
    public static final long MAX_BALANCE = 9_007_199_254_740_991L;

    public Account(UUID id, long balance) {
        this(id, balance, "INR", "paise");
    }
}
