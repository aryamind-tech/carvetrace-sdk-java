/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.pii;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class HmacPseudonymizerTest {

    private static final String KEY_ID = "test-key";
    private static final byte[] KEY = "0123456789abcdef0123456789abcdef".getBytes();

    private PseudonymKeyStore keyStore() {
        return new EnvPseudonymKeyStore(
                KEY_ID,
                Map.of("CARVETRACE_PII_KEY_TEST_KEY", Base64.getEncoder().encodeToString(KEY)));
    }

    @Test
    void deterministic_same_input_same_output() {
        HmacPseudonymizer p = new HmacPseudonymizer(keyStore());
        String a = p.pseudonymize("email", "alice@example.com");
        String b = p.pseudonymize("email", "alice@example.com");
        assertEquals(a, b);
    }

    @Test
    void different_inputs_produce_different_outputs() {
        HmacPseudonymizer p = new HmacPseudonymizer(keyStore());
        String a = p.pseudonymize("email", "alice@example.com");
        String b = p.pseudonymize("email", "bob@example.com");
        assertNotEquals(a, b);
    }

    @Test
    void category_prefix_applied() {
        HmacPseudonymizer p = new HmacPseudonymizer(keyStore());
        assertTrue(p.pseudonymize("email", "x").startsWith("email:"));
        assertFalse(p.pseudonymize("", "x").contains(":"));
    }

    @Test
    void hmac_is_irreversible() {
        HmacPseudonymizer p = new HmacPseudonymizer(keyStore());
        Optional<String> recovered = p.reidentify(p.pseudonymize("email", "x"), "email");
        assertTrue(recovered.isEmpty(), "HMAC must be irreversible");
    }

    @Test
    void missing_key_throws() {
        PseudonymKeyStore empty = new EnvPseudonymKeyStore("missing", Map.of());
        HmacPseudonymizer p = new HmacPseudonymizer(empty);
        assertThrows(IllegalStateException.class, () -> p.pseudonymize("c", "x"));
    }

    @Test
    void env_keystore_lists_known_keys() {
        EnvPseudonymKeyStore ks = (EnvPseudonymKeyStore) keyStore();
        assertEquals(KEY_ID, ks.activeKeyId());
        assertTrue(ks.keyIds().contains(KEY_ID));
    }
}
