package dev.mmatokovic.pantrio.infra.jdbc;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class OracleDataIntegrityMessagesShould {

    @Test
    void describeDuplicateBarcodeRegardlessOfSchema() {
        assertThat(OracleDataIntegrityMessages.describe(violation(1, "PANTRIO_TEST.IDX_ITEMS_BARCODE")))
            .isEqualTo("Item with same barcode already exists");
    }

    @Test
    void distinguishMissingParentFromBlockedParentDelete() {
        assertThat(OracleDataIntegrityMessages.describe(violation(2291, "PANTRIO.FK_ITEM_INSTANCE_ITEM")))
            .isEqualTo("Referenced item does not exist");

        assertThat(OracleDataIntegrityMessages.describe(violation(2292, "PANTRIO.FK_ITEM_INSTANCE_ITEM")))
            .isEqualTo("Item is still stocked in a storage");
    }

    @Test
    void describeUnclassifiedFailureWithoutExposingDatabaseDetails() {
        assertThat(OracleDataIntegrityMessages.describe(new DataIntegrityViolationException("database failure")))
            .isEqualTo("Data integrity violation");
    }

    private static DataIntegrityViolationException violation(int errorCode, String constraintName) {
        var jdbcFailure = new SQLException("database failure", "23000", errorCode);
        return new DataIntegrityViolationException("write failed",
            new ConstraintViolationException("constraint violation", jdbcFailure, constraintName));
    }
}
