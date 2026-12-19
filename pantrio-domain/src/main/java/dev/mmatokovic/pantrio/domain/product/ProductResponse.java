package dev.mmatokovic.pantrio.domain.product;

import org.jspecify.annotations.Nullable;

public record ProductResponse(
    @Nullable String name,
    @Nullable String barcode,
    @Nullable Long quantity,
    @Nullable String unit,
    @Nullable String pictureUrl
) { }
