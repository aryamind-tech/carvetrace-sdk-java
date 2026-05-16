/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.pii;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EnvPseudonymKeyStoreTest {

    @Test
    void lookup_hits_for_existing_key() {
        byte[] key = new byte[] {1, 2, 3, 4};
        Map<String, String> env =
                Map.of("CARVETRACE_PII_KEY_PROD", Base64.getEncoder().encodeToString(key));
        EnvPseudonymKeyStore store = new EnvPseudonymKeyStore("prod", env);
        var got = store.lookup("prod");
        assertTrue(got.isPresent());
        assertArrayEquals(key, got.get());
    }

    @Test
    void lookup_misses_for_missing_key() {
        EnvPseudonymKeyStore store = new EnvPseudonymKeyStore("missing", new HashMap<>());
        assertTrue(store.lookup("missing").isEmpty());
    }

    @Test
    void key_ids_lists_registered_keys() {
        Map<String, String> env =
                Map.of(
                        "CARVETRACE_PII_KEY_PROD", "aGVsbG8=",
                        "CARVETRACE_PII_KEY_TEST_KEY", "d29ybGQ=",
                        "UNRELATED_VAR", "ignored");
        EnvPseudonymKeyStore store = new EnvPseudonymKeyStore("prod", env);
        assertTrue(store.keyIds().contains("prod"));
        assertTrue(store.keyIds().contains("test-key"));
        assertEquals(2, store.keyIds().size());
    }

    @Test
    void key_id_underscore_converted_to_hyphen_in_lookup() {
        // CARVETRACE_PII_KEY_TEST_KEY → keyId "test-key"
        byte[] key = new byte[] {5, 6, 7};
        Map<String, String> env =
                Map.of("CARVETRACE_PII_KEY_TEST_KEY", Base64.getEncoder().encodeToString(key));
        EnvPseudonymKeyStore store = new EnvPseudonymKeyStore("test-key", env);
        var got = store.lookup("test-key");
        assertTrue(got.isPresent());
        assertArrayEquals(key, got.get());
    }

    @Test
    void active_key_id_is_constructor_arg() {
        EnvPseudonymKeyStore store = new EnvPseudonymKeyStore("alpha", Map.of());
        assertEquals("alpha", store.activeKeyId());
    }

    @Test
    void null_active_key_id_rejected() {
        assertThrows(NullPointerException.class, () -> new EnvPseudonymKeyStore(null, Map.of()));
    }
}
