package dev.mmatokovic.pantrio.infra.jdbc;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Locale;
import java.util.Map;

public final class OracleDataIntegrityMessages {

    private static final int ORA_CHILD_RECORD_FOUND = 2292;

    private static final Map<String, String> REFERENCE_AND_DUPLICATE_MESSAGES = Map.of(
        "idx_items_barcode", "Item with same barcode already exists",
        "idx_storage_name", "Storage with this name already exists",
        "fk_item_instance_storage", "Referenced storage does not exist",
        "fk_item_instance_item", "Referenced item does not exist",
        "uk_item_instance_storage_item", "Item instance with same storage and item already exists"
    );

    private static final Map<String, String> PARENT_DELETE_MESSAGES = Map.of(
        "fk_item_instance_storage", "Storage still holds stock",
        "fk_item_instance_item", "Item is still stocked in a storage"
    );

    private OracleDataIntegrityMessages() {
    }

    public static String describe(DataIntegrityViolationException failure) {
        if (!(failure.getCause() instanceof ConstraintViolationException violation)) {
            return "Data integrity violation";
        }
        var constraintName = violation.getConstraintName();
        if (constraintName == null) {
            return "Data integrity violation";
        }
        var messages = violation.getErrorCode() == ORA_CHILD_RECORD_FOUND ? PARENT_DELETE_MESSAGES : REFERENCE_AND_DUPLICATE_MESSAGES;
        return messages.getOrDefault(withoutSchema(constraintName), constraintFallback(violation.getKind()));
    }

    private static String withoutSchema(String constraintName) {
        return constraintName.substring(constraintName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    private static String constraintFallback(@Nullable ConstraintKind kind) {
        return kind == null ? "Data constraint violation" : "Data constraint violation " + kind.name().toLowerCase(Locale.ROOT);
    }
}
