/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class EventSignerTest {

    private static KeyPair keyPair;

    @BeforeAll
    static void generateKey() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        keyPair = g.generateKeyPair();
    }

    @Test
    void sign_produces_non_empty_signature() {
        EventSigner s = new EventSigner(keyPair.getPrivate());
        byte[] payload = "test-payload".getBytes();
        byte[] sig = s.sign(payload);
        assertNotNull(sig);
        assertTrue(sig.length > 0);
    }

    @Test
    void signature_verifies_with_public_key() throws Exception {
        EventSigner s = new EventSigner(keyPair.getPrivate());
        byte[] payload = "verify-me".getBytes();
        byte[] sig = s.sign(payload);
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(keyPair.getPublic());
        verifier.update(payload);
        assertTrue(verifier.verify(sig));
    }

    @Test
    void different_payloads_produce_different_signatures() {
        EventSigner s = new EventSigner(keyPair.getPrivate());
        byte[] sig1 = s.sign("a".getBytes());
        byte[] sig2 = s.sign("b".getBytes());
        // ECDSA is non-deterministic; but the two signatures should not be equal anyway
        assertNotEquals(java.util.Arrays.hashCode(sig1), java.util.Arrays.hashCode(sig2));
    }

    @Test
    void null_private_key_rejected() {
        assertThrows(NullPointerException.class, () -> new EventSigner(null));
    }
}
