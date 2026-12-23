package com.rainy.verify.data;

public record LinkedAccount(
    String mcUuid,
    String mcName,
    String mcNameLower,
    String discordId,
    long linkedAtMillis
) {}
