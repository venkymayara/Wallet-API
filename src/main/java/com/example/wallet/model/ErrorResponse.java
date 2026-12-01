package com.example.wallet.model;

public record ErrorResponse(ErrorDetail error) {
    public record ErrorDetail(String code, String message) {}
}
