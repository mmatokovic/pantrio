package dev.mmatokovic.pantrio.infra.jdbc;

import org.jspecify.annotations.Nullable;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Map;

/** Uses only structured PostgreSQL diagnostics; server message/detail may contain row values. */
public final class PostgresDataIntegrityMessages {

    private static final Map<String, String> UNIQUE = Map.of(
        "idx_items_barcode", "Item with same barcode already exists",
        "idx_storage_name", "Storage with this name already exists",
        "uk_item_instance_storage_item", "Item instance with same storage and item already exists"
    );

    private static final Map<String, String> CHILD_REFERENCE = Map.of(
        "fk_item_instance_storage", "Referenced storage does not exist",
        "fk_item_instance_item", "Referenced item does not exist"
    );

    private static final Map<String, String> PARENT_DELETE = Map.of(
        "fk_item_instance_storage", "Storage still holds stock",
        "fk_item_instance_item", "Item is still stocked in a storage"
    );

    private PostgresDataIntegrityMessages() {
    }

    /** Returns null for a non-PostgreSQL failure so the existing Oracle mapping remains intact. */
    public static @Nullable String describe(DataIntegrityViolationException failure, boolean deleting) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof PSQLException sql) {
                var serverError = sql.getServerErrorMessage();
                var constraint = serverError == null ? null : serverError.getConstraint();
                var state = sql.getSQLState();
                if (constraint != null && "23505".equals(state)) {
                    return UNIQUE.getOrDefault(constraint, "Data integrity violation");
                }
                if (constraint != null && "23503".equals(state)) {
                    return (deleting ? PARENT_DELETE : CHILD_REFERENCE).getOrDefault(constraint, "Data integrity violation");
                }
                return "Data integrity violation";
            }
        }
        return null;
    }
}
