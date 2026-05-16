/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.pii;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HmacPseudonymizerEdgeTest {

    private PseudonymKeyStore ks() {
        byte[] key = "0123456789abcdef0123456789abcdef".getBytes();
        return new EnvPseudonymKeyStore(
                "k", Map.of("CARVETRACE_PII_KEY_K", Base64.getEncoder().encodeToString(key)));
    }

    @Test
    void empty_category_no_prefix() {
        HmacPseudonymizer p = new HmacPseudonymizer(ks());
        String out = p.pseudonymize("", "user-12345");
        assertFalse(out.contains(":"), "no colon when category empty");
        assertEquals(64, out.length(), "hex SHA-256 = 64 chars");
    }

    @Test
    void null_category_no_prefix() {
        HmacPseudonymizer p = new HmacPseudonymizer(ks());
        String out = p.pseudonymize(null, "user-12345");
        assertFalse(out.contains(":"));
    }

    @Test
    void large_plaintext_handled() {
        HmacPseudonymizer p = new HmacPseudonymizer(ks());
        byte[] data = new byte[100_000];
        java.util.Arrays.fill(data, (byte) 'X');
        String plaintext = new String(data);
        String out = p.pseudonymize("blob", plaintext);
        assertTrue(out.startsWith("blob:"));
        assertEquals(5 + 64, out.length()); // "blob:" + 64 hex chars
    }

    @Test
    void key_id_explicit_constructor() {
        HmacPseudonymizer p = new HmacPseudonymizer(ks(), "k");
        assertEquals("k", p.keyId());
    }

    @Test
    void null_keystore_rejected() {
        assertThrows(NullPointerException.class, () -> new HmacPseudonymizer(null));
        assertThrows(NullPointerException.class, () -> new HmacPseudonymizer(ks(), null));
    }
}
