package dev.mmatokovic.pantrio.domain.product;

import org.jspecify.annotations.Nullable;

public record Product(
    @Nullable String code,
    @Nullable String productName,
    @Nullable Long quantity,
    @Nullable String unit,
    @Nullable String imageUrl
) { }
