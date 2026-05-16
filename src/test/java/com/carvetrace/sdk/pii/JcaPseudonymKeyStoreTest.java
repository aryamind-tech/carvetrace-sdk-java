/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.pii;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JcaPseudonymKeyStoreTest {

    private static final char[] STORE_PW = "store-pass".toCharArray();
    private static final char[] KEY_PW = "key-pass".toCharArray();

    private Path buildKeyStore(@TempDir Path tmp, String alias, byte[] keyBytes)
            throws KeyStoreException, IOException, CertificateException, NoSuchAlgorithmException {
        Path ksPath = tmp.resolve("test.p12");
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, STORE_PW);
        ks.setKeyEntry(alias, new SecretKeySpec(keyBytes, "AES"), KEY_PW, null);
        try (OutputStream os = Files.newOutputStream(ksPath)) {
            ks.store(os, STORE_PW);
        }
        return ksPath;
    }

    @Test
    void lookup_returns_key_bytes(@TempDir Path tmp) throws Exception {
        byte[] key = "0123456789abcdef0123456789abcdef".getBytes();
        Path ksPath = buildKeyStore(tmp, "prod", key);
        JcaPseudonymKeyStore store = new JcaPseudonymKeyStore(ksPath, STORE_PW, KEY_PW, "prod");
        var got = store.lookup("prod");
        assertTrue(got.isPresent());
        assertArrayEquals(key, got.get());
    }

    @Test
    void lookup_misses_for_unknown_alias(@TempDir Path tmp) throws Exception {
        Path ksPath = buildKeyStore(tmp, "prod", "abc".getBytes());
        JcaPseudonymKeyStore store = new JcaPseudonymKeyStore(ksPath, STORE_PW, KEY_PW, "prod");
        assertTrue(store.lookup("unknown").isEmpty());
    }

    @Test
    void key_ids_lists_aliases(@TempDir Path tmp) throws Exception {
        Path ksPath = buildKeyStore(tmp, "prod", "abc".getBytes());
        JcaPseudonymKeyStore store = new JcaPseudonymKeyStore(ksPath, STORE_PW, KEY_PW, "prod");
        assertTrue(store.keyIds().contains("prod"));
    }

    @Test
    void active_key_id_from_constructor(@TempDir Path tmp) throws Exception {
        Path ksPath = buildKeyStore(tmp, "prod", "abc".getBytes());
        JcaPseudonymKeyStore store = new JcaPseudonymKeyStore(ksPath, STORE_PW, KEY_PW, "prod");
        assertEquals("prod", store.activeKeyId());
    }
}
