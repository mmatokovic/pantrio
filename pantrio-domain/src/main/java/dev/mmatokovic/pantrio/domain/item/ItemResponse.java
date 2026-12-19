package dev.mmatokovic.pantrio.domain.item;

import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;

public record ItemResponse(
    Long id,
    String name,
    @Nullable String remarks,
    @Nullable String barcode,
    @Nullable UnitEnum unit,
    @Nullable String pictureUrl,
    Boolean disabled,
    LocalDateTime createdAt,
    @Nullable LocalDateTime updatedAt
) { }
