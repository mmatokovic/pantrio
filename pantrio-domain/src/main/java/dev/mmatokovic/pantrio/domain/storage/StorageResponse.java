package dev.mmatokovic.pantrio.domain.storage;

import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;

public record StorageResponse(
    Long id,
    String name,
    @Nullable String description,
    boolean disabled,
    LocalDateTime createdAt,
    LocalDateTime updatedAt
) { }
