package com.epam_final_project.trainerworkload.logging;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransactionIdsTest {

    @ParameterizedTest
    @ValueSource(strings = {"3f2b8c1e-5d4a-4b7f-9e1c-2a6d8f0b4c3e", "tx-123", "a", "order:42_retry.1"})
    void usableIds_shouldBeReused(String id) {
        assertTrue(TransactionIds.isUsable(id));
        assertEquals(id, TransactionIds.reuseOrCreate(id));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"tx 1", "tx\nINFO fake log line", "tx\r", "<script>", "tx;rm",
            "12345678901234567890123456789012345678901234567890123456789012345"})
    void unusableIds_shouldBeReplacedByANewUuid(String id) {
        assertFalse(TransactionIds.isUsable(id));
        String replacement = TransactionIds.reuseOrCreate(id);
        assertNotEquals(id, replacement);
        assertTrue(replacement.matches("[0-9a-f-]{36}"));
    }

    @ParameterizedTest
    @ValueSource(ints = {42})
    void nonStringValues_shouldNotBeReused(int value) {
        assertFalse(TransactionIds.isUsable(value));
    }
}
