package com.rainy.verify.data;

public record PendingCode(
    String code,
    String mcUuid,
    String mcName,
    String mcNameLower,
    long expiresAtMillis
) {
    public boolean isExpired(long nowMillis) {
        return nowMillis >= expiresAtMillis;
    }
}
