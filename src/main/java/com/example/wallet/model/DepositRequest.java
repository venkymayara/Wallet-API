package com.example.wallet.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record DepositRequest(@NotNull @Positive @Max(Account.MAX_BALANCE) Long amount) {}
